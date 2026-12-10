package com.thinkfree.drive.download.service;

import tools.jackson.databind.ObjectMapper;
import com.thinkfree.drive.download.token.MultiDownloadPayload;
import com.thinkfree.drive.global.exception.ApiRuntimeException;
import com.thinkfree.drive.resource.exception.ResourceErrorCode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.util.LinkedHashSet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DownloadTokenServiceTest {

    private DownloadTokenService service;

    @BeforeEach
    void setUp() {
        service = newService("test-secret", Duration.ofMinutes(5));
    }

    private static DownloadTokenService newService(String secret, Duration expire) {
        // 앱과 같은 Spring 기본 설정(모르는 필드 무시) — DownloadItem 은 getter 때문에 필드가 더 직렬화된다
        ObjectMapper objectMapper = JsonMapper.builder().disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).build();
        DownloadTokenService s = new DownloadTokenService(objectMapper);
        ReflectionTestUtils.setField(s, "secretKey", secret);
        ReflectionTestUtils.setField(s, "expire", expire);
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

        assertThat(service.validateAndParseMulti(service.createSignedUrlForMulti(items, 3)).rl()).hasSize(1);
        String expired = newService("test-secret", Duration.ofMinutes(-1)).createSignedUrlForMulti(items, 3);
        assertInvalid(() -> service.validateAndParseMulti(expired), "expired");
    }

    private static void assertInvalid(org.assertj.core.api.ThrowableAssert.ThrowingCallable call, String... reasons) {
        assertThatThrownBy(call)
                .isInstanceOfSatisfying(ApiRuntimeException.class, e -> {
                    assertThat(e.getCode()).isEqualTo(ResourceErrorCode.INVALID_DOWNLOAD_TOKEN);
                    assertThat(e.getCode().getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(e.getContext().get("reason")).isIn((Object[]) reasons);
                });
    }
}
