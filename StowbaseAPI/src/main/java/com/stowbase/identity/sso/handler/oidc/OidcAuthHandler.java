package com.stowbase.identity.sso.handler.oidc;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Ticker;
import com.stowbase.common.constants.StowbaseConstants;
import com.stowbase.common.exception.ApiRuntimeException;
import com.stowbase.common.restclient.config.RestClientFactory;
import com.stowbase.common.restclient.exception.ExternalApiException;
import com.stowbase.identity.sso.constants.SsoConstants;
import com.stowbase.identity.sso.exception.SsoErrorCode;
import com.stowbase.identity.sso.handler.SsoAuthHandler;
import com.stowbase.identity.sso.handler.params.OidcCallbackParams;
import com.stowbase.identity.sso.handler.params.SsoCallbackParams;
import com.stowbase.identity.sso.model.SsoUserInfo;
import com.stowbase.identity.sso.protocol.data.SsoProtocolData;
import com.stowbase.identity.sso.protocol.oidc.data.SsoOidcConfigData;
import com.stowbase.identity.sso.provider.data.SsoProviderData;
import com.stowbase.identity.sso.provider.enums.SsoProviderProtocolType;
import io.micrometer.common.util.StringUtils;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * OIDC 로그인 — 디스커버리 문서·RestClient·JwtDecoder 를 캐시한다.
 * <ul>
 *   <li>디스커버리: 받은 뒤 {@link #DISCOVERY_TTL} 이면 만료 — IdP 의 엔드포인트·{@code jwks_uri} 변경이 재기동 없이 반영된다.
 *       토큰 교환·ID Token 검증이 실패하면 그 issuer 의 디스커버리를 바로 버려 다음 시도에서 다시 받는다</li>
 *   <li>디코더: 키 {@code issuer|jwksUri|clientId} — 검증기가 issuer·aud 를 품고 있어 셋 중 하나라도 바뀌면 새로 만든다.
 *       JWK 키 회전은 디코더 안(Nimbus JWK 소스)이 모르는 kid 를 보면 다시 받는다</li>
 *   <li>모두 크기 상한 — 관리자가 issuer URL 을 바꿔 가며 저장해도 무한히 쌓이지 않는다</li>
 * </ul>
 */
@Slf4j
@Component
public class OidcAuthHandler implements SsoAuthHandler {

    static final Duration DISCOVERY_TTL = Duration.ofHours(1);
    static final Duration IDLE_TTL = Duration.ofHours(6);
    static final long MAX_ENTRIES = 1_000;

    private final Cache<String, RestClient> clientCache;
    private final Cache<String, OidcDiscoveryDocument> discoveryCache;
    private final Cache<String, JwtDecoder> decoderCache;

    private final RestClientFactory restClientFactory;

    @Autowired
    public OidcAuthHandler(RestClientFactory restClientFactory) {
        this(restClientFactory, Ticker.systemTicker());
    }

    OidcAuthHandler(RestClientFactory restClientFactory, Ticker ticker) {
        this.restClientFactory = restClientFactory;
        this.clientCache = Caffeine.newBuilder()
                .ticker(ticker)
                .expireAfterAccess(IDLE_TTL)
                .maximumSize(MAX_ENTRIES)
                .build();
        this.discoveryCache = Caffeine.newBuilder()
                .ticker(ticker)
                .expireAfterWrite(DISCOVERY_TTL)
                .maximumSize(MAX_ENTRIES)
                .build();
        this.decoderCache = Caffeine.newBuilder()
                .ticker(ticker)
                .expireAfterAccess(IDLE_TTL)
                .maximumSize(MAX_ENTRIES)
                .build();
    }

    @Override
    public SsoProviderProtocolType supports() {
        return SsoProviderProtocolType.OIDC;
    }

    @Override
    public String callbackPath() {
        return SsoConstants.Oidc.OIDC_CALLBACK_PATH;
    }

    @Override
    public String buildAuthorizationUrl(
            SsoProtocolData ssoProtocolData, String state, String redirectUri, OidcBrowserBinding binding) {
        SsoOidcConfigData oidcConfig = (SsoOidcConfigData) ssoProtocolData;
        OidcDiscoveryDocument discovery = fetchDiscovery(oidcConfig.getIssuerUrl());
        // PKCE 를 지원하지 않는 IdP 는 모르는 파라미터를 무시한다(RFC 7636 §5) — 항상 보낸다
        return UriComponentsBuilder.fromUriString(discovery.authorizationEndpoint())
                .queryParam(SsoConstants.Oidc.PARAM_RESPONSE_TYPE, SsoConstants.Oidc.DEFAULT_RESPONSE_TYPE)
                .queryParam(SsoConstants.Oidc.PARAM_CLIENT_ID, oidcConfig.getClientId())
                .queryParam(SsoConstants.Oidc.PARAM_REDIRECT_URI, redirectUri)
                .queryParam(SsoConstants.Oidc.PARAM_SCOPE, resolveScopes(oidcConfig.getScopes()))
                .queryParam(SsoConstants.Oidc.PARAM_STATE, state)
                .queryParam(SsoConstants.Oidc.PARAM_NONCE, binding.nonce())
                .queryParam(SsoConstants.Oidc.PARAM_CODE_CHALLENGE, binding.codeChallenge())
                .queryParam(SsoConstants.Oidc.PARAM_CODE_CHALLENGE_METHOD, SsoConstants.Oidc.CODE_CHALLENGE_METHOD_S256)
                .build()
                .encode()
                .toUriString();
    }

    private String resolveScopes(String scopes) {
        return StringUtils.isBlank(scopes) ? SsoConstants.Oidc.DEFAULT_SCOPES : scopes;
    }

    private RestClient clientFor(String baseUrl) {
        return clientCache.get(baseUrl, restClientFactory::createGuardedRestClient);
    }

    private OidcDiscoveryDocument fetchDiscovery(String issuerUrl) {
        // 실패(예외)는 캐시에 남지 않는다 — 다음 요청이 다시 받는다
        return discoveryCache.get(issuerUrl, url -> {
            try {
                OidcDiscoveryDocument doc = clientFor(url)
                        .get()
                        .uri(SsoConstants.Oidc.DISCOVERY_PATH)
                        .retrieve()
                        .body(OidcDiscoveryDocument.class);

                if (doc == null) {
                    throw ApiRuntimeException.type(SsoErrorCode.OIDC_DISCOVERY_FAILED);
                }
                // OIDC Discovery §4.3 — 문서의 issuer 는 조회에 쓴 issuer 와 같아야 한다.
                // 다르면 이 문서가 다른 IdP 를 사칭할 수 있으므로 쓰지 않는다(끝 슬래시 차이만 허용)
                if (!sameIssuer(doc.issuer(), url)) {
                    log.error("[OIDC] Discovery issuer 불일치. configured : {}, discovered : {}", url, doc.issuer());
                    throw ApiRuntimeException.type(SsoErrorCode.OIDC_DISCOVERY_FAILED);
                }
                // 빠지면 로그인 시작·토큰 교환·검증에서 null 로 500 이 난다 — 받은 자리에서 디스커버리 실패로 거른다
                if (StringUtils.isBlank(doc.authorizationEndpoint())
                        || StringUtils.isBlank(doc.tokenEndpoint())
                        || StringUtils.isBlank(doc.jwksUri())) {
                    log.error("[OIDC] Discovery 필수 항목 누락. issuerUrl : {}", url);
                    throw ApiRuntimeException.type(SsoErrorCode.OIDC_DISCOVERY_FAILED);
                }
                log.info("[OIDC] Discovery 조회 완료. issuerUrl : {}", url);
                return doc;
            } catch (ExternalApiException | RestClientException | IllegalArgumentException e) {
                // RestClientException: 연결 실패, JSON 이 아닌 본문(리다이렉트를 끈 3xx 포함). IllegalArgumentException: 표준에 없는 상태 코드
                log.error("[OIDC] Discovery 조회 실패. issuerUrl : {}", url, e);
                throw ApiRuntimeException.type(SsoErrorCode.OIDC_DISCOVERY_FAILED);
            }
        });
    }

    static boolean sameIssuer(String discovered, String configured) {
        if (discovered == null || configured == null) {
            return false;
        }
        return stripTrailingSlash(discovered).equals(stripTrailingSlash(configured));
    }

    private static String stripTrailingSlash(String url) {
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }

    @Override
    public SsoUserInfo handleCallback(SsoProviderData provider, SsoProtocolData config, SsoCallbackParams params) {

        OidcCallbackParams oidcParams = (OidcCallbackParams) params;
        SsoOidcConfigData oidcConfig = (SsoOidcConfigData) config;
        OidcDiscoveryDocument discovery = fetchDiscovery(oidcConfig.getIssuerUrl());

        Jwt idToken;
        try {
            OidcTokenResponse tokenResponse = exchangeCode(
                    oidcConfig,
                    discovery,
                    oidcParams.code(),
                    oidcParams.redirectUri(),
                    oidcParams.binding().codeVerifier());
            log.info("[OIDC] token exchange 완료. providerSeq : {}", oidcConfig.getSsoProviderSeq());
            idToken = validateIdToken(tokenResponse.idToken(), discovery, oidcConfig.getClientId());
        } catch (RuntimeException e) {
            // 엔드포인트·jwks_uri 가 바뀌었을 수 있다 — 다음 시도에서 디스커버리를 다시 받는다
            discoveryCache.invalidate(oidcConfig.getIssuerUrl());
            throw e;
        }

        // nonce 는 요청마다 달라 캐시된 디코더에 넣을 수 없다 — 디코딩 뒤 따로 본다.
        // 디스커버리 탓이 아니므로 위 try 밖에서(디스커버리를 버리지 않는다)
        verifyNonce(idToken, oidcParams.binding().nonce());

        String subject = idToken.getSubject();
        String email = idToken.getClaimAsString(StowbaseConstants.EMAIL);
        String name = idToken.getClaimAsString(StowbaseConstants.NAME);
        Boolean emailVerified = readEmailVerified(idToken);

        log.info(
                "[OIDC] claims 추출 완료. providerSeq : {}, email : {}, emailVerified : {}",
                oidcConfig.getSsoProviderSeq(),
                StringUtils.isBlank(email) ? "없음" : "존재",
                emailVerified);

        return new SsoUserInfo(subject, email, name, emailVerified);
    }

    static void verifyNonce(Jwt idToken, String expectedNonce) {
        String actual = idToken.getClaimAsString(SsoConstants.Oidc.CLAIM_NONCE);
        if (actual == null
                || !MessageDigest.isEqual(
                        actual.getBytes(StandardCharsets.US_ASCII),
                        expectedNonce.getBytes(StandardCharsets.US_ASCII))) {
            log.error("[OIDC] ID Token nonce 불일치 또는 없음");
            throw ApiRuntimeException.type(SsoErrorCode.OIDC_INVALID_ID_TOKEN);
        }
    }

    /** {@code email_verified} 는 boolean 이 원칙이지만 문자열 "true"/"false" 로 주는 IdP 도 있다 */
    static Boolean readEmailVerified(Jwt idToken) {
        Object raw = idToken.getClaim(SsoConstants.Oidc.CLAIM_EMAIL_VERIFIED);
        if (raw instanceof Boolean b) {
            return b;
        }
        if (raw instanceof String s) {
            if ("true".equalsIgnoreCase(s)) return Boolean.TRUE;
            if ("false".equalsIgnoreCase(s)) return Boolean.FALSE;
        }
        return null;
    }

    private OidcTokenResponse exchangeCode(
            SsoOidcConfigData config,
            OidcDiscoveryDocument discovery,
            String code,
            String redirectUri,
            String codeVerifier) {

        String basicAuth = buildBasicAuthHeader(config.getClientId(), config.getClientSecret());

        MultiValueMap<String, String> body = new LinkedMultiValueMap<>();
        body.add(SsoConstants.Oidc.PARAM_GRANT_TYPE, SsoConstants.Oidc.DEFAULT_GRANT_TYPE);
        body.add(SsoConstants.Oidc.PARAM_CODE, code);
        body.add(SsoConstants.Oidc.PARAM_REDIRECT_URI, redirectUri);
        body.add(SsoConstants.Oidc.PARAM_CODE_VERIFIER, codeVerifier);

        try {
            OidcTokenResponse response = clientFor(discovery.tokenEndpoint())
                    .post()
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .header(HttpHeaders.AUTHORIZATION, basicAuth)
                    .body(body)
                    .retrieve()
                    .body(OidcTokenResponse.class);

            if (response == null || StringUtils.isBlank(response.idToken())) {
                log.error("[OIDC] token 응답에 id_token 이 없음.");
                throw ApiRuntimeException.type(SsoErrorCode.OIDC_TOKEN_EXCHANGE_FAILED);
            }
            return response;
        } catch (ExternalApiException | RestClientException | IllegalArgumentException e) {
            log.error("[OIDC] token exchange 실패.", e);
            throw ApiRuntimeException.type(SsoErrorCode.OIDC_TOKEN_EXCHANGE_FAILED);
        }
    }

    /**
     * client_secret_basic — RFC 6749 §2.3.1 은 client_id·secret 을 각각 form-urlencode 한 뒤 ":" 로 잇게 한다.
     * 인코딩하지 않으면 client_id 에 ":" 가 있거나 secret 에 "%"·"+" 같은 문자가 있을 때 IdP 가 다른 값으로 읽는다.
     * Spring Security 의 OAuth2 클라이언트도 기본으로 이렇게 보낸다.
     */
    static String buildBasicAuthHeader(String clientId, String clientSecret) {
        String credentials = URLEncoder.encode(clientId, StandardCharsets.UTF_8) + ":"
                + URLEncoder.encode(clientSecret, StandardCharsets.UTF_8);
        return StowbaseConstants.BASIC_AUTH_PREFIX
                + Base64.getEncoder().encodeToString(credentials.getBytes(StandardCharsets.UTF_8));
    }

    /** 검증기가 issuer·aud·허용 알고리즘을 품으므로 모두 키에 — 이전엔 issuer 가 빠져 issuer 만 바뀌면 옛 issuer 로 검증했다 */
    static String decoderKey(String issuerUrl, String jwksUri, String clientId, Set<SignatureAlgorithm> algorithms) {
        return issuerUrl + "|" + jwksUri + "|" + clientId + "|"
                + algorithms.stream().map(SignatureAlgorithm::getName).sorted().toList();
    }

    /**
     * ID Token 서명 알고리즘 — 디스커버리가 알린 것 중 공개키 방식만. 디코더 기본값은 RS256 하나라 ES256·PS256 IdP 는 늘 실패했다.
     * HS* 는 client_secret 을 키로 쓰는 방식이라 JWKS 디코더로 검증할 수 없고, 섞이면 알고리즘 혼동 여지만 생기므로 뺀다.
     * 알린 값이 없거나 쓸 수 있는 게 없으면 OIDC 필수인 RS256(OIDC Core §15.1).
     */
    static Set<SignatureAlgorithm> idTokenAlgorithms(List<String> advertised) {
        Set<SignatureAlgorithm> algorithms = new HashSet<>();
        if (advertised != null) {
            for (String name : advertised) {
                SignatureAlgorithm algorithm = SignatureAlgorithm.from(name);
                if (algorithm != null) {
                    algorithms.add(algorithm);
                }
            }
        }
        if (algorithms.isEmpty()) {
            algorithms.add(SignatureAlgorithm.RS256);
        }
        return algorithms;
    }

    private Jwt validateIdToken(String idToken, OidcDiscoveryDocument discovery, String clientId) {
        String jwksUri = discovery.jwksUri();
        String issuerUrl = discovery.issuer();
        Set<SignatureAlgorithm> algorithms = idTokenAlgorithms(discovery.idTokenSigningAlgValuesSupported());
        try {
            return decoderFor(issuerUrl, jwksUri, clientId, algorithms).decode(idToken);
        } catch (Exception e) {
            // 디코더 생성 실패(잘못된 jwks_uri 등)도 검증 실패로 — 콜백에서 500 이 나가지 않게
            log.error("[OIDC] ID Token 검증 실패.", e);
            throw ApiRuntimeException.type(SsoErrorCode.OIDC_INVALID_ID_TOKEN);
        }
    }

    private JwtDecoder decoderFor(
            String issuerUrl, String jwksUri, String clientId, Set<SignatureAlgorithm> algorithms) {
        return decoderCache.get(decoderKey(issuerUrl, jwksUri, clientId, algorithms), k -> {
            NimbusJwtDecoder nimbusDecoder = NimbusJwtDecoder.withJwkSetUri(jwksUri)
                    .jwsAlgorithms(set -> set.addAll(algorithms))
                    .restOperations(restClientFactory.guardedRestOperations())
                    .build();

            OAuth2TokenValidator<Jwt> audienceValidator = token -> {
                List<String> audience = token.getAudience();
                if (audience != null && audience.contains(clientId)) {
                    return OAuth2TokenValidatorResult.success();
                }
                return OAuth2TokenValidatorResult.failure(
                        new OAuth2Error("invalid_token", "ID Token aud에 client_id가 없음: " + clientId, null));
            };

            OAuth2TokenValidator<Jwt> combined = new DelegatingOAuth2TokenValidator<>(
                    JwtValidators.createDefaultWithIssuer(issuerUrl), audienceValidator);
            nimbusDecoder.setJwtValidator(combined);
            return nimbusDecoder;
        });
    }
}
