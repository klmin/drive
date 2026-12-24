package com.stowbase.identity.adapter.in.web.loginsetting.request;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.stowbase.identity.sso.protocol.jwt.enums.KeySourceType;
import com.stowbase.identity.sso.provider.enums.SsoProviderProtocolType;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import java.util.Set;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

/** 로그인 오류 이동 URL 은 화면이 그대로 이동에 쓰므로 http(s) 절대 URL 만 저장한다. */
class JwtConfigRequestTest {

    private static Set<ConstraintViolation<ProviderItemRequest>> validate(String errorRedirectUrl) {
        var config = new JwtConfigRequest(
                SsoProviderProtocolType.JWT,
                "https://issuer.example.com",
                null,
                KeySourceType.JWKS,
                null,
                "https://issuer.example.com/jwks",
                "email",
                errorRedirectUrl);
        // 관리자·슈퍼관리자 저장 요청이 감싸는 ProviderItemRequest 의 @Valid 로 전파되는지까지 본다
        var item = new ProviderItemRequest(null, "JWT", null, config);
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            return factory.getValidator().validate(item);
        }
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"https://idp.example/error", "http://idp.example/error?x=1", "HTTPS://IDP.EXAMPLE/"})
    void acceptsUnsetOrHttpUrl(String url) {
        assertTrue(validate(url).isEmpty());
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "javascript:alert(1)",
                "JavaScript:alert(1)",
                "data:text/html,<script>alert(1)</script>",
                "//evil.example",
                "/relative/path",
                "https://",
                "https://idp.example/a b",
                " https://idp.example/"
            })
    void rejectsOtherSchemesAndMalformedUrls(String url) {
        var violations = validate(url);
        assertEquals(1, violations.size());
        assertEquals(
                "config.errorRedirectUrl",
                violations.iterator().next().getPropertyPath().toString());
    }
}
