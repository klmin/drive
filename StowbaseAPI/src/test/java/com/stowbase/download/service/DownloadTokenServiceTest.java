package com.thinkfree.drive.download.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.thinkfree.drive.apikey.data.ApiKeyRef;
import com.thinkfree.drive.download.token.MultiDownloadPayload;
import com.thinkfree.drive.global.enums.AuthSource;
import com.thinkfree.drive.global.exception.ApiRuntimeException;
import com.thinkfree.drive.global.security.CustomUserDetails;
import com.thinkfree.drive.global.security.UserDetailDto;
import com.thinkfree.drive.resource.exception.ResourceErrorCode;
import com.thinkfree.drive.user.enums.RoleType;
import java.time.Duration;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

class DownloadTokenServiceTest {

    private DownloadTokenService service;

    @BeforeEach
    void setUp() {
        service = newService("test-secret", Duration.ofMinutes(5));
    }

    @AfterEach
    void logout() {
        SecurityContextHolder.clearContext();
    }

    private static DownloadTokenService newService(String secret, Duration expire) {
        // 앱과 같은 Spring 기본 설정(모르는 필드 무시) — DownloadItem 은 getter 때문에 필드가 더 직렬화된다
        ObjectMapper objectMapper = JsonMapper.builder()
                .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                .build();
        DownloadTokenService s = new DownloadTokenService(objectMapper);
        ReflectionTestUtils.setField(s, "secretKey", secret);
        ReflectionTestUtils.setField(s, "expire", expire);
        ReflectionTestUtils.setField(s, "resumableExpire", expire);
        s.init();
        return s;
    }

    @Test
    @DisplayName("발급한 토큰은 검증을 통과하고 payload 를 돌려준다")
    void roundTrip() {
        String token = service.createSignedUrl(10L, 3, null, 3);

        var payload = service.validateAndParse(token);

        assertThat(payload.resourceSeq()).isEqualTo(10L);
        assertThat(payload.requestUserSeq()).isEqualTo(3);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"FAKE_DOWNLOAD_TOKEN", "a.b.c", "abc.", "%%%.%%%"})
    @DisplayName("형식이 틀린 토큰은 400 INVALID_DOWNLOAD_TOKEN")
    void malformed(String token) {
        assertInvalid(() -> service.validateAndParse(token), "format", "signature");
    }

    @Test
    @DisplayName("뒤에 점을 붙인 토큰은 거절 — 다른 토큰인 척해 토큰마다 세는 사용 제한을 피하지 못하게")
    void trailingDots() {
        String token = service.createSignedUrl(10L, 3, null, 3);

        assertInvalid(() -> service.validateAndParse(token + "."), "format");
        assertInvalid(() -> service.validateAndParse(token + ".."), "format");
    }

    @Test
    @DisplayName("서명이 틀린 토큰은 400 INVALID_DOWNLOAD_TOKEN")
    void wrongSignature() {
        String token = newService("other-secret", Duration.ofMinutes(5)).createSignedUrl(10L, 3, null, 3);

        assertInvalid(() -> service.validateAndParse(token), "signature");
    }

    @Test
    @DisplayName("만료된 토큰은 400 INVALID_DOWNLOAD_TOKEN")
    void expired() {
        String token = newService("test-secret", Duration.ofMinutes(-1)).createSignedUrl(10L, 3, null, 3);

        assertInvalid(() -> service.validateAndParse(token), "expired");
    }

    @Test
    @DisplayName("다중 다운로드 토큰도 같은 방식으로 검증한다")
    void multiRoundTripAndExpired() {
        var items = new LinkedHashSet<MultiDownloadPayload.DownloadItem>();
        items.add(new MultiDownloadPayload.DownloadItem(null, 10L));

        assertThat(service.validateAndParseMulti(service.createSignedUrlForMulti(items, 3))
                        .rl())
                .hasSize(1);
        String expired = newService("test-secret", Duration.ofMinutes(-1)).createSignedUrlForMulti(items, 3);
        assertInvalid(() -> service.validateAndParseMulti(expired), "expired");
    }

    @Test
    @DisplayName("파일·버전 링크는 이어받기용 수명, 폴더·여러 항목 zip 링크는 짧은 수명을 쓴다")
    void resumableLinksLiveLonger() {
        ReflectionTestUtils.setField(service, "expire", Duration.ofMinutes(-1));
        ReflectionTestUtils.setField(service, "resumableExpire", Duration.ofHours(6));
        var items = new LinkedHashSet<>(java.util.List.of(new MultiDownloadPayload.DownloadItem(null, 10L)));

        long fiveHoursLater = System.currentTimeMillis() + Duration.ofHours(5).toMillis();
        assertThat(service.validateAndParse(service.createSignedUrl(10L, 3, null, 3))
                        .expiresAt())
                .isGreaterThan(fiveHoursLater);
        assertThat(service.validateAndParseVersion(service.createSignedUrlForVersion(10L, 1L, null, 3))
                        .expiresAt())
                .isGreaterThan(fiveHoursLater);
        String folder = service.createSignedUrlForFolder(10L, 3, null, 3);
        String multi = service.createSignedUrlForMulti(items, 3);
        assertInvalid(() -> service.validateAndParse(folder), "expired");
        assertInvalid(() -> service.validateAndParseMulti(multi), "expired");
    }

    @Test
    @DisplayName("API Key 로 발급한 링크에는 종류와 상관없이 그 키를 싣고, 로그인 사용자가 발급한 링크에는 싣지 않는다")
    void carriesIssuerApiKey() {
        var key = new ApiKeyRef(5, "hash");
        loginAs(AuthSource.EXTERNAL, key);
        assertThat(issuerKeys()).containsExactly(key, key, key, key);

        loginAs(AuthSource.INTERNAL, null);
        assertThat(issuerKeys()).containsExactly(null, null, null, null);
    }

    private List<ApiKeyRef> issuerKeys() {
        return Arrays.asList(
                service.validateAndParse(service.createSignedUrl(10L, 3, null, 3))
                        .apiKey(),
                service.validateAndParseVersion(service.createSignedUrlForVersion(10L, 1L, null, 3))
                        .apiKey(),
                service.validateAndParse(service.createSignedUrlForFolder(10L, 3, null, 3))
                        .apiKey(),
                service.validateAndParseMulti(service.createSignedUrlForMulti(new LinkedHashSet<>(), 3))
                        .apiKey());
    }

    private static void loginAs(AuthSource source, ApiKeyRef key) {
        var details = new CustomUserDetails(
                new UserDetailDto(3, "u", "u", RoleType.USER.getAuthority(), source, 1, null, null, key));
        SecurityContextHolder.getContext()
                .setAuthentication(new UsernamePasswordAuthenticationToken(details, "", details.getAuthorities()));
    }

    private static void assertInvalid(org.assertj.core.api.ThrowableAssert.ThrowingCallable call, String... reasons) {
        assertThatThrownBy(call).isInstanceOfSatisfying(ApiRuntimeException.class, e -> {
            assertThat(e.getCode()).isEqualTo(ResourceErrorCode.INVALID_DOWNLOAD_TOKEN);
            assertThat(e.getCode().getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
            assertThat(e.getContext().get("reason")).isIn((Object[]) reasons);
        });
    }
}
