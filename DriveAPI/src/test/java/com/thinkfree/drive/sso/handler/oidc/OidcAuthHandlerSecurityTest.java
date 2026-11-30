package com.thinkfree.drive.sso.handler.oidc;

import com.github.benmanes.caffeine.cache.Ticker;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import com.thinkfree.drive.global.exception.ApiRuntimeException;
import com.thinkfree.drive.restclient.config.RestClientFactory;
import com.thinkfree.drive.sso.exception.SsoErrorCode;
import com.thinkfree.drive.sso.handler.params.OidcCallbackParams;
import com.thinkfree.drive.sso.model.SsoUserInfo;
import com.thinkfree.drive.sso.protocol.oidc.data.SsoOidcConfigData;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.Date;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** OIDC 로그인 보안 — PKCE·nonce·discovery issuer 일치·email_verified. 로컬 HTTP 서버를 IdP 로 띄우고 실제로 서명한 ID Token 을 돌려준다. */
@DisplayName("OidcAuthHandler — PKCE·nonce·issuer·email_verified")
class OidcAuthHandlerSecurityTest {

    private static final String CLIENT_ID = "drive";
    private static final String REDIRECT = "https://drive.test/callback";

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

    @BeforeEach
    void startIdp() throws Exception {
        signingKey = new RSAKeyGenerator(2048).keyID("k1").generate();
        idp = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        base = "http://127.0.0.1:" + idp.getAddress().getPort();
        discoveredIssuer.set(base);

        idp.createContext("/.well-known/openid-configuration", ex -> json(ex,
                "{\"issuer\":\"" + discoveredIssuer.get() + "\",\"authorization_endpoint\":\"" + base + "/authorize"
                        + "\",\"token_endpoint\":\"" + base + "/token\",\"jwks_uri\":\"" + base + "/jwks\"}"));
        idp.createContext("/jwks", ex -> json(ex, new JWKSet(signingKey.toPublicJWK()).toString()));
        idp.createContext("/token", ex -> {
            String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            tokenRequest.set(parseForm(body));
            json(ex, "{\"access_token\":\"at\",\"token_type\":\"Bearer\",\"id_token\":\"" + idToken() + "\"}");
        });
        idp.start();

        RestClientFactory factory = mock(RestClientFactory.class);
        when(factory.createGuardedRestClient(anyString())).thenAnswer(inv -> RestClient.create((String) inv.getArgument(0)));
        when(factory.guardedRestOperations()).thenReturn(new RestTemplate());
        handler = new OidcAuthHandler(factory, Ticker.systemTicker());
        config = SsoOidcConfigData.builder().ssoProviderSeq(1).issuerUrl(base).clientId(CLIENT_ID).clientSecret("test-secret").build();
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
        String expectedChallenge = Base64.getUrlEncoder().withoutPadding().encodeToString(
                MessageDigest.getInstance("SHA-256").digest(binding.codeVerifier().getBytes(StandardCharsets.US_ASCII)));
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
        idTokenNonce.set(OidcBrowserBinding.create().nonce());   // 다른 로그인의 nonce

        assertThatThrownBy(() -> handler.handleCallback(null, config,
                new OidcCallbackParams("code", REDIRECT, OidcBrowserBinding.create())))
                .isInstanceOfSatisfying(ApiRuntimeException.class,
                        e -> assertThat(e.getCode()).isEqualTo(SsoErrorCode.OIDC_INVALID_ID_TOKEN));
    }

    @Test
    @DisplayName("ID Token 에 nonce 가 없으면 거절")
    void missingNonceRejected() {
        idTokenNonce.set(null);

        assertThatThrownBy(() -> handler.handleCallback(null, config,
                new OidcCallbackParams("code", REDIRECT, OidcBrowserBinding.create())))
                .isInstanceOfSatisfying(ApiRuntimeException.class,
                        e -> assertThat(e.getCode()).isEqualTo(SsoErrorCode.OIDC_INVALID_ID_TOKEN));
    }

    @Test
    @DisplayName("discovery 문서의 issuer 가 설정한 issuer 와 다르면 그 문서를 쓰지 않는다")
    void discoveryIssuerMismatchRejected() {
        discoveredIssuer.set("https://evil.example.test");

        assertThatThrownBy(() -> handler.buildAuthorizationUrl(config, "state", REDIRECT, OidcBrowserBinding.create()))
                .isInstanceOfSatisfying(ApiRuntimeException.class,
                        e -> assertThat(e.getCode()).isEqualTo(SsoErrorCode.OIDC_DISCOVERY_FAILED));
    }

    @Test
    @DisplayName("issuer 비교는 끝 슬래시 차이만 허용한다")
    void issuerTrailingSlashTolerated() {
        assertThat(OidcAuthHandler.sameIssuer("https://idp.test/realms/a/", "https://idp.test/realms/a")).isTrue();
        assertThat(OidcAuthHandler.sameIssuer("https://idp.test/realms/a", "https://idp.test/realms/b")).isFalse();
        assertThat(OidcAuthHandler.sameIssuer(null, "https://idp.test")).isFalse();
    }

    @Test
    @DisplayName("email_verified — boolean·문자열을 읽고, 없으면 null")
    void emailVerifiedParsing() {
        OidcBrowserBinding binding = OidcBrowserBinding.create();
        idTokenNonce.set(binding.nonce());

        claimsCustomizer.set(b -> b.claim("email_verified", "false"));
        assertThat(handler.handleCallback(null, config, new OidcCallbackParams("code", REDIRECT, binding)).emailVerified()).isFalse();

        claimsCustomizer.set(b -> {});
        assertThat(handler.handleCallback(null, config, new OidcCallbackParams("code", REDIRECT, binding)).emailVerified()).isNull();
    }

    @Test
    @DisplayName("브라우저 바인딩 — 같은 비밀값만 state 해시와 맞는다")
    void browserBindingMatches() {
        OidcBrowserBinding binding = OidcBrowserBinding.create();

        assertThat(OidcBrowserBinding.matches(binding.secret(), binding.bindingHash())).isTrue();
        assertThat(OidcBrowserBinding.matches(OidcBrowserBinding.create().secret(), binding.bindingHash())).isFalse();
        assertThat(OidcBrowserBinding.matches(null, binding.bindingHash())).isFalse();
        assertThat(OidcBrowserBinding.matches("", binding.bindingHash())).isFalse();
        assertThat(OidcBrowserBinding.matches(binding.secret(), null)).as("바인딩 없는 옛 state").isFalse();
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
            SignedJWT jwt = new SignedJWT(
                    new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(signingKey.getKeyID()).type(JOSEObjectType.JWT).build(),
                    claims.build());
            jwt.sign(new RSASSASigner(signingKey));
            return jwt.serialize();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static Map<String, String> parseForm(String body) {
        return java.util.Arrays.stream(body.split("&"))
                .map(p -> p.split("=", 2))
                .collect(Collectors.toMap(
                        kv -> URLDecoder.decode(kv[0], StandardCharsets.UTF_8),
                        kv -> kv.length > 1 ? URLDecoder.decode(kv[1], StandardCharsets.UTF_8) : ""));
    }

    private static void json(HttpExchange ex, String json) throws IOException {
        byte[] body = json.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().add("Content-Type", "application/json");
        ex.sendResponseHeaders(200, body.length);
        ex.getResponseBody().write(body);
        ex.close();
    }
}
