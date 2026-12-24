package com.stowbase.identity.sso.handler.oidc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.github.benmanes.caffeine.cache.Ticker;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.ECDSASigner;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.ECKeyGenerator;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.stowbase.common.exception.ApiRuntimeException;
import com.stowbase.common.restclient.config.RestClientFactory;
import com.stowbase.identity.sso.exception.SsoErrorCode;
import com.stowbase.identity.sso.handler.params.OidcCallbackParams;
import com.stowbase.identity.sso.model.SsoUserInfo;
import com.stowbase.identity.sso.protocol.oidc.data.SsoOidcConfigData;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

/** OIDC 로그인 보안 — PKCE·nonce·discovery issuer 일치·email_verified. 로컬 HTTP 서버를 IdP 로 띄우고 실제로 서명한 ID Token 을 돌려준다. */
@DisplayName("OidcAuthHandler — PKCE·nonce·issuer·email_verified")
class OidcAuthHandlerSecurityTest {

    private static final String CLIENT_ID = "stowbase";
    private static final String REDIRECT = "https://stowbase.test/callback";

    private HttpServer idp;
    private String base;
    private RSAKey signingKey;
    private OidcAuthHandler handler;
    private SsoOidcConfigData config;

    /** discovery 가 돌려줄 issuer — 기본은 조회 주소와 같다 */
    private final AtomicReference<String> discoveredIssuer = new AtomicReference<>();
    /** 토큰 엔드포인트가 받은 form 본문 */
    private final AtomicReference<Map<String, String>> tokenRequest = new AtomicReference<>();
    /** ID Token 클레임을 테스트마다 바꾼다 */
    private final AtomicReference<Consumer<JWTClaimsSet.Builder>> claimsCustomizer = new AtomicReference<>(b -> {});
    /** 발급할 ID Token 의 nonce — 기본은 요청 바인딩의 nonce */
    private final AtomicReference<String> idTokenNonce = new AtomicReference<>();
    /** ID Token 서명 알고리즘 — RS256(RSA 키) 또는 ES256(EC 키) */
    private final AtomicReference<JWSAlgorithm> signingAlg = new AtomicReference<>(JWSAlgorithm.RS256);
    /** discovery 에 덧붙일 JSON 필드(앞에 쉼표 포함) */
    private final AtomicReference<String> discoveryExtra = new AtomicReference<>("");
    /** discovery 에서 token_endpoint 를 뺄지 */
    private final AtomicReference<Boolean> omitTokenEndpoint = new AtomicReference<>(false);
    /** 토큰 엔드포인트가 JSON 대신 HTML 을 돌려줄지(로그인 페이지·프록시 오류 페이지 흉내) */
    private final AtomicReference<Boolean> tokenReturnsHtml = new AtomicReference<>(false);

    private ECKey ecKey;

    @BeforeEach
    void startIdp() throws Exception {
        signingKey = new RSAKeyGenerator(2048).keyID("k1").generate();
        ecKey = new ECKeyGenerator(Curve.P_256).keyID("k2").generate();
        idp = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        base = "http://127.0.0.1:" + idp.getAddress().getPort();
        discoveredIssuer.set(base);

        idp.createContext(
                "/.well-known/openid-configuration",
                ex -> json(
                        ex,
                        "{\"issuer\":\"" + discoveredIssuer.get() + "\",\"authorization_endpoint\":\"" + base
                                + "/authorize\""
                                + (omitTokenEndpoint.get() ? "" : ",\"token_endpoint\":\"" + base + "/token\"")
                                + ",\"jwks_uri\":\"" + base + "/jwks\"" + discoveryExtra.get() + "}"));
        idp.createContext(
                "/jwks",
                ex -> json(ex, new JWKSet(List.<JWK>of(signingKey.toPublicJWK(), ecKey.toPublicJWK())).toString()));
        idp.createContext("/token", ex -> {
            String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            tokenRequest.set(parseForm(body));
            if (tokenReturnsHtml.get()) {
                respond(ex, "text/html", "<html><body>login</body></html>");
                return;
            }
            json(ex, "{\"access_token\":\"at\",\"token_type\":\"Bearer\",\"id_token\":\"" + idToken() + "\"}");
        });
        idp.start();

        RestClientFactory factory = mock(RestClientFactory.class);
        when(factory.createGuardedRestClient(anyString()))
                .thenAnswer(inv -> RestClient.create((String) inv.getArgument(0)));
        @SuppressWarnings("removal") // RestClientFactory#guardedRestOperations 참고
        RestTemplate jwksRestOperations = new RestTemplate();
        when(factory.guardedRestOperations()).thenReturn(jwksRestOperations);
        handler = new OidcAuthHandler(factory, Ticker.systemTicker());
        config = SsoOidcConfigData.builder()
                .ssoProviderSeq(1)
                .issuerUrl(base)
                .clientId(CLIENT_ID)
                .clientSecret("test-secret")
                .build();
    }

    @AfterEach
    void stopIdp() {
        idp.stop(0);
    }

    @Test
    @DisplayName("인가 요청에 nonce 와 PKCE S256 challenge 가 실리고, challenge 는 verifier 의 SHA-256 이다")
    void authorizationUrlCarriesNonceAndPkce() throws Exception {
        OidcBrowserBinding binding = OidcBrowserBinding.create();

        String url = handler.buildAuthorizationUrl(config, "state", REDIRECT, binding);
        var params = UriComponentsBuilder.fromUriString(url).build().getQueryParams();

        assertThat(params.getFirst("nonce")).isEqualTo(binding.nonce());
        assertThat(params.getFirst("code_challenge_method")).isEqualTo("S256");
        String expectedChallenge = Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(MessageDigest.getInstance("SHA-256")
                        .digest(binding.codeVerifier().getBytes(StandardCharsets.US_ASCII)));
        assertThat(params.getFirst("code_challenge")).isEqualTo(expectedChallenge);
        assertThat(url).doesNotContain(binding.secret());
        assertThat(binding.codeVerifier()).hasSize(43).matches("[A-Za-z0-9_-]+");
    }

    @Test
    @DisplayName("정상 흐름 — 토큰 교환에 code_verifier 를 보내고, nonce 가 맞으면 사용자 정보를 돌려준다")
    void happyPathSendsVerifierAndChecksNonce() {
        OidcBrowserBinding binding = OidcBrowserBinding.create();
        idTokenNonce.set(binding.nonce());
        claimsCustomizer.set(b -> b.claim("email", "user@example.test").claim("email_verified", true));

        SsoUserInfo info = handler.handleCallback(null, config, new OidcCallbackParams("code", REDIRECT, binding));

        assertThat(tokenRequest.get()).containsEntry("code_verifier", binding.codeVerifier());
        assertThat(info.subject()).isEqualTo("sub-1");
        assertThat(info.email()).isEqualTo("user@example.test");
        assertThat(info.emailVerified()).isTrue();
    }

    @Test
    @DisplayName("ID Token nonce 가 이 브라우저의 nonce 와 다르면 거절 — 다른 로그인에서 나온 토큰 재사용 차단")
    void nonceMismatchRejected() {
        idTokenNonce.set(OidcBrowserBinding.create().nonce()); // 다른 로그인의 nonce

        assertThatThrownBy(() -> handler.handleCallback(
                        null, config, new OidcCallbackParams("code", REDIRECT, OidcBrowserBinding.create())))
                .isInstanceOfSatisfying(
                        ApiRuntimeException.class,
                        e -> assertThat(e.getCode()).isEqualTo(SsoErrorCode.OIDC_INVALID_ID_TOKEN));
    }

    @Test
    @DisplayName("ID Token 에 nonce 가 없으면 거절")
    void missingNonceRejected() {
        idTokenNonce.set(null);

        assertThatThrownBy(() -> handler.handleCallback(
                        null, config, new OidcCallbackParams("code", REDIRECT, OidcBrowserBinding.create())))
                .isInstanceOfSatisfying(
                        ApiRuntimeException.class,
                        e -> assertThat(e.getCode()).isEqualTo(SsoErrorCode.OIDC_INVALID_ID_TOKEN));
    }

    @Test
    @DisplayName("discovery 문서의 issuer 가 설정한 issuer 와 다르면 그 문서를 쓰지 않는다")
    void discoveryIssuerMismatchRejected() {
        discoveredIssuer.set("https://evil.example.test");

        assertThatThrownBy(() -> handler.buildAuthorizationUrl(config, "state", REDIRECT, OidcBrowserBinding.create()))
                .isInstanceOfSatisfying(
                        ApiRuntimeException.class,
                        e -> assertThat(e.getCode()).isEqualTo(SsoErrorCode.OIDC_DISCOVERY_FAILED));
    }

    @Test
    @DisplayName("discovery 에 token_endpoint 가 없으면 로그인 시작에서 디스커버리 실패 — null 로 500 이 나지 않는다")
    void discoveryMissingEndpointRejected() {
        omitTokenEndpoint.set(true);

        assertThatThrownBy(() -> handler.buildAuthorizationUrl(config, "state", REDIRECT, OidcBrowserBinding.create()))
                .isInstanceOfSatisfying(
                        ApiRuntimeException.class,
                        e -> assertThat(e.getCode()).isEqualTo(SsoErrorCode.OIDC_DISCOVERY_FAILED));
    }

    @Test
    @DisplayName("토큰 엔드포인트가 JSON 이 아닌 본문을 주면 토큰 교환 실패 — 원래 예외가 콜백 밖으로 나가지 않는다")
    void nonJsonTokenResponseRejected() {
        tokenReturnsHtml.set(true);
        OidcBrowserBinding binding = OidcBrowserBinding.create();

        assertThatThrownBy(
                        () -> handler.handleCallback(null, config, new OidcCallbackParams("code", REDIRECT, binding)))
                .isInstanceOfSatisfying(
                        ApiRuntimeException.class,
                        e -> assertThat(e.getCode()).isEqualTo(SsoErrorCode.OIDC_TOKEN_EXCHANGE_FAILED));
    }

    @Test
    @DisplayName("ES256 — discovery 가 알리면 받고, 알리지 않으면 기본(RS256)만 받아 거절")
    void idTokenAlgorithmFollowsDiscovery() {
        OidcBrowserBinding binding = OidcBrowserBinding.create();
        idTokenNonce.set(binding.nonce());
        signingAlg.set(JWSAlgorithm.ES256);

        assertThatThrownBy(
                        () -> handler.handleCallback(null, config, new OidcCallbackParams("code", REDIRECT, binding)))
                .as("알리지 않은 ES256")
                .isInstanceOfSatisfying(
                        ApiRuntimeException.class,
                        e -> assertThat(e.getCode()).isEqualTo(SsoErrorCode.OIDC_INVALID_ID_TOKEN));

        // 검증 실패로 디스커버리 캐시가 비워졌다 — 다음 시도는 바뀐 문서를 받는다
        discoveryExtra.set(",\"id_token_signing_alg_values_supported\":[\"RS256\",\"ES256\"]");
        assertThat(handler.handleCallback(null, config, new OidcCallbackParams("code", REDIRECT, binding))
                        .subject())
                .isEqualTo("sub-1");
    }

    @Test
    @DisplayName("허용 알고리즘 — 공개키 방식만, HS·none·모르는 값은 빼고, 남는 게 없으면 RS256")
    void idTokenAlgorithmsFilter() {
        assertThat(OidcAuthHandler.idTokenAlgorithms(List.of("HS256", "none", "ES256", "PS256", "XX")))
                .containsExactlyInAnyOrder(SignatureAlgorithm.ES256, SignatureAlgorithm.PS256);
        assertThat(OidcAuthHandler.idTokenAlgorithms(List.of("HS256"))).containsExactly(SignatureAlgorithm.RS256);
        assertThat(OidcAuthHandler.idTokenAlgorithms(null)).containsExactly(SignatureAlgorithm.RS256);
    }

    @Test
    @DisplayName("issuer 비교는 끝 슬래시 차이만 허용한다")
    void issuerTrailingSlashTolerated() {
        assertThat(OidcAuthHandler.sameIssuer("https://idp.test/realms/a/", "https://idp.test/realms/a"))
                .isTrue();
        assertThat(OidcAuthHandler.sameIssuer("https://idp.test/realms/a", "https://idp.test/realms/b"))
                .isFalse();
        assertThat(OidcAuthHandler.sameIssuer(null, "https://idp.test")).isFalse();
    }

    @Test
    @DisplayName("email_verified — boolean·문자열을 읽고, 없으면 null")
    void emailVerifiedParsing() {
        OidcBrowserBinding binding = OidcBrowserBinding.create();
        idTokenNonce.set(binding.nonce());

        claimsCustomizer.set(b -> b.claim("email_verified", "false"));
        assertThat(handler.handleCallback(null, config, new OidcCallbackParams("code", REDIRECT, binding))
                        .emailVerified())
                .isFalse();

        claimsCustomizer.set(b -> {});
        assertThat(handler.handleCallback(null, config, new OidcCallbackParams("code", REDIRECT, binding))
                        .emailVerified())
                .isNull();
    }

    @Test
    @DisplayName("브라우저 바인딩 — 같은 비밀값만 state 해시와 맞는다")
    void browserBindingMatches() {
        OidcBrowserBinding binding = OidcBrowserBinding.create();

        assertThat(OidcBrowserBinding.matches(binding.secret(), binding.bindingHash()))
                .isTrue();
        assertThat(OidcBrowserBinding.matches(OidcBrowserBinding.create().secret(), binding.bindingHash()))
                .isFalse();
        assertThat(OidcBrowserBinding.matches(null, binding.bindingHash())).isFalse();
        assertThat(OidcBrowserBinding.matches("", binding.bindingHash())).isFalse();
        assertThat(OidcBrowserBinding.matches(binding.secret(), null))
                .as("바인딩 없는 옛 state")
                .isFalse();
        assertThat(binding.toString()).doesNotContain(binding.secret());
    }

    private String idToken() {
        try {
            Date now = new Date();
            JWTClaimsSet.Builder claims = new JWTClaimsSet.Builder()
                    .issuer(base)
                    .subject("sub-1")
                    .audience(CLIENT_ID)
                    .issueTime(now)
                    .expirationTime(new Date(now.getTime() + 60_000));
            if (idTokenNonce.get() != null) {
                claims.claim("nonce", idTokenNonce.get());
            }
            claimsCustomizer.get().accept(claims);
            boolean ec = JWSAlgorithm.ES256.equals(signingAlg.get());
            SignedJWT jwt = new SignedJWT(
                    new JWSHeader.Builder(signingAlg.get())
                            .keyID(ec ? ecKey.getKeyID() : signingKey.getKeyID())
                            .type(JOSEObjectType.JWT)
                            .build(),
                    claims.build());
            jwt.sign(ec ? new ECDSASigner(ecKey) : new RSASSASigner(signingKey));
            return jwt.serialize();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    @DisplayName("Basic 인증 — client_id·secret 을 각각 form-urlencode 한 뒤 잇는다(RFC 6749 §2.3.1)")
    void basicAuthFormUrlEncodesCredentials() {
        String header = OidcAuthHandler.buildBasicAuthHeader("urn:stowbase:client", "p@ss+w%rd ok");

        String decoded = new String(
                Base64.getDecoder().decode(header.substring(header.indexOf(' ') + 1)), StandardCharsets.UTF_8);
        assertThat(decoded).isEqualTo("urn%3Astowbase%3Aclient:p%40ss%2Bw%25rd+ok");
        // IdP 쪽에서 첫 ":" 로 나눠 디코드하면 원래 값이 된다
        String[] parts = decoded.split(":", 2);
        assertThat(URLDecoder.decode(parts[0], StandardCharsets.UTF_8)).isEqualTo("urn:stowbase:client");
        assertThat(URLDecoder.decode(parts[1], StandardCharsets.UTF_8)).isEqualTo("p@ss+w%rd ok");
    }

    @Test
    @DisplayName("Basic 인증 — 영숫자·-._ 만 쓰는 흔한 값은 인코딩 전과 같다")
    void basicAuthPlainCredentialsUnchanged() {
        String header = OidcAuthHandler.buildBasicAuthHeader("stowbase-client", "s3cr3t_Value.1");

        assertThat(header)
                .endsWith(Base64.getEncoder()
                        .encodeToString("stowbase-client:s3cr3t_Value.1".getBytes(StandardCharsets.UTF_8)));
    }

    private static Map<String, String> parseForm(String body) {
        return java.util.Arrays.stream(body.split("&"))
                .map(p -> p.split("=", 2))
                .collect(Collectors.toMap(
                        kv -> URLDecoder.decode(kv[0], StandardCharsets.UTF_8),
                        kv -> kv.length > 1 ? URLDecoder.decode(kv[1], StandardCharsets.UTF_8) : ""));
    }

    private static void json(HttpExchange ex, String json) throws IOException {
        respond(ex, "application/json", json);
    }

    private static void respond(HttpExchange ex, String contentType, String text) throws IOException {
        byte[] body = text.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().add("Content-Type", contentType);
        ex.sendResponseHeaders(200, body.length);
        ex.getResponseBody().write(body);
        ex.close();
    }
}
