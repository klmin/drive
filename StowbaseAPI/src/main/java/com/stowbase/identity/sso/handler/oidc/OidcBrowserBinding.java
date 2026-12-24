package com.stowbase.identity.sso.handler.oidc;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * OIDC 로그인 한 번을 시작한 브라우저에 묶는 값들.
 * <p>
 * 로그인 시작 때 임의 비밀값 하나를 만들어 HttpOnly 쿠키에만 둔다. 나머지는 이 비밀값에서 계산한다.
 * <ul>
 *   <li>{@link #bindingHash()} — state JWT 에 넣는다. 콜백에서 쿠키 값의 해시와 비교해 "이 브라우저가 시작한 로그인"인지 본다(로그인 CSRF 차단)</li>
 *   <li>{@link #nonce()} — 인가 요청에 보내고, ID Token 의 {@code nonce} 와 비교한다</li>
 *   <li>{@link #codeVerifier()}·{@link #codeChallenge()} — PKCE(S256). challenge 는 인가 요청에, verifier 는 토큰 교환에</li>
 * </ul>
 * 비밀값 자체는 URL·IdP 로 나가지 않는다. state·nonce·challenge 는 모두 해시라 비밀값을 되돌릴 수 없다.
 */
public record OidcBrowserBinding(String secret) {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Base64.Encoder B64URL = Base64.getUrlEncoder().withoutPadding();

    public static OidcBrowserBinding create() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return new OidcBrowserBinding(B64URL.encodeToString(bytes));
    }

    public String bindingHash() {
        return sha256("bind|" + secret);
    }

    public String nonce() {
        return sha256("nonce|" + secret);
    }

    /** RFC 7636 — 43자 base64url, 허용 문자 범위 안 */
    public String codeVerifier() {
        return sha256("pkce|" + secret);
    }

    public String codeChallenge() {
        return sha256(codeVerifier());
    }

    /** 콜백의 쿠키 값이 state 에 담긴 해시와 맞는지 — 타이밍 안전 비교 */
    public static boolean matches(String cookieSecret, String expectedBindingHash) {
        if (cookieSecret == null || cookieSecret.isBlank() || expectedBindingHash == null) {
            return false;
        }
        return MessageDigest.isEqual(
                new OidcBrowserBinding(cookieSecret).bindingHash().getBytes(StandardCharsets.US_ASCII),
                expectedBindingHash.getBytes(StandardCharsets.US_ASCII));
    }

    private static String sha256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return B64URL.encodeToString(digest.digest(value.getBytes(StandardCharsets.US_ASCII)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public String toString() {
        return "OidcBrowserBinding[secret=***]";
    }
}
