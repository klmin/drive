package com.thinkfree.drive.global.observation;

import static com.thinkfree.drive.global.observation.SensitiveParameterMasker.isSensitive;
import static com.thinkfree.drive.global.observation.SensitiveParameterMasker.mask;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class SensitiveParameterMaskerTest {

    @ParameterizedTest
    @CsvSource(quoteCharacter = '`', textBlock = """
            t=abc&sk=%EB%B3%B4&X-Amz-Signature=dead&flag&ps=, t=***&sk=%EB%B3%B4&X-Amz-Signature=***&flag&ps=
            t=, t=***
            dt=a.b-c==&ss=1, dt=***&ss=1
            access%5Ftoken=abc, access%5Ftoken=***
            redirect=%2Fs%2F%3Ft%3Dabc%26x%3D1&y=2, redirect=%2Fs%2F%3Ft%3D***%26x%3D1&y=2
            redirect=%252Fs%253Fdt%253Dabc%2526x%253D1, redirect=%252Fs%253Fdt%253D***%2526x%253D1
            redirect=/s?t=abc&y=2, redirect=/s?t=***&y=2
            code=a%26b&y=2, code=***&y=2
            st=MY&ps=50&pfs=12, st=MY&ps=50&pfs=12
            """)
    @DisplayName("민감 값만 가리고 나머지와 원래 인코딩은 그대로 둔다 — 다른 값 안에 인코딩된 주소도 본다")
    void masksQuery(String query, String expected) {
        assertThat(mask(query)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource(quoteCharacter = '`', textBlock = """
            "GET /f?dt=abc HTTP/1.1" | 200 | "http://h/s?t=x" | "UA", "GET /f?dt=*** HTTP/1.1" | 200 | "http://h/s?t=***" | "UA"
            "GET /t/acme/api/v1/shares/link/abc-1?x=1 HTTP/1.1", "GET /t/acme/api/v1/shares/link/***?x=1 HTTP/1.1"
            "GET /api/v1/files HTTP/1.1" | 200 | "-", "GET /api/v1/files HTTP/1.1" | 200 | "-"
            """)
    @DisplayName("로그 한 줄에서 요청 주소·Referer·공유 링크 경로의 토큰을 가린다")
    void masksLogLine(String line, String expected) {
        assertThat(mask(line)).isEqualTo(expected);
    }

    @Test
    @DisplayName("아주 긴 주소도 바로 끝난다 — 정규식이 스택을 넘치거나 되짚느라 느려지지 않는다")
    void handlesLongUrl() {
        String name = "a".repeat(200_000);
        String pairs = "&a=%3F".repeat(50_000);

        assertThat(assertTimeoutPreemptively(Duration.ofSeconds(5), () -> mask(name + "?t=abc" + pairs)))
                .isEqualTo(name + "?t=***" + pairs);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "t",
                "T",
                "dt",
                "key",
                "code",
                "state",
                "ticket",
                "access_token",
                "id_token",
                "refresh_token",
                "client_secret",
                "password",
                "X-Amz-Credential",
                "x-amz-security-token",
                "apiKey",
                "api_key",
                "access%5Ftoken"
            })
    @DisplayName("토큰·키·서명 계열 이름은 민감으로 본다")
    void sensitiveNames(String name) {
        assertThat(isSensitive(name)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"st", "ps", "pfs", "sk", "sort", "cursor", "keyword"})
    @DisplayName("일반 조회 파라미터는 가리지 않는다")
    void normalNames(String name) {
        assertThat(isSensitive(name)).isFalse();
    }
}
