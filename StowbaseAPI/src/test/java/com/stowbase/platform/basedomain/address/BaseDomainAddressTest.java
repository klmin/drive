package com.stowbase.platform.basedomain.address;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.stowbase.common.exception.ApiRuntimeException;
import com.stowbase.platform.basedomain.exception.BaseDomainErrorCode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

@DisplayName("BaseDomainAddress.parse — [scheme://]host[:port] 모양 검사·분해 (호스트 종류는 주소 모드가 판단)")
class BaseDomainAddressTest {

    @ParameterizedTest(name = "{0} → scheme={1}, host={2}, port={3}")
    @CsvSource(
            nullValues = "null",
            value = {
                "stowbase.example.com,                 null,  stowbase.example.com, null",
                "stowbase.example.com:8443,            null,  stowbase.example.com, 8443",
                "https://stowbase.example.com,         https, stowbase.example.com, null",
                "https://stowbase.example.com:8443,    https, stowbase.example.com, 8443",
                "http://192.168.0.10:8080,          http,  192.168.0.10,      8080",
                "192.168.0.10,                      null,  192.168.0.10,      null",
                "localhost:3000,                    null,  localhost,         3000",
                "HTTPS://Stowbase.Example.COM,         https, stowbase.example.com, null",
                "'  https://stowbase.example.com/  ',  https, stowbase.example.com, null",
                "https://stowbase.example.com:443,     https, stowbase.example.com, null",
                "http://stowbase.example.com:80,       http,  stowbase.example.com, null",
                "http://stowbase.example.com:443,      http,  stowbase.example.com, 443",
                "stowbase.example.com:443,             https, stowbase.example.com, null", // 스킴 없는 443 → https 추론
                "stowbase.example.com:80,              http,  stowbase.example.com, null", // 스킴 없는 80 → http 추론
                "192.168.0.10:80,                   http,  192.168.0.10,      null",
                "stowbase.example.com:8080,            null,  stowbase.example.com, 8080", // 그 외 포트는 추론하지 않음
                "stowbase.example.com:1,               null,  stowbase.example.com, 1",
                "stowbase.example.com:65535,           null,  stowbase.example.com, 65535",
            })
    void parses(String input, String scheme, String host, Integer port) {
        BaseDomainAddress address = BaseDomainAddress.parse(input);

        assertThat(address.scheme()).isEqualTo(scheme);
        assertThat(address.host()).isEqualTo(host);
        assertThat(address.port()).isEqualTo(port);
    }

    @ParameterizedTest(name = "거부: {0}")
    @ValueSource(
            strings = {
                "ftp://stowbase.example.com", // 스킴은 http·https 만
                "://stowbase.example.com",
                "https://",
                "stowbase.example.com:", // 빈 포트
                "stowbase.example.com:0", // 포트 범위
                "stowbase.example.com:65536",
                "stowbase.example.com:123456",
                "stowbase.example.com:80a",
                "https://stowbase.example.com/app", // 경로
                "stowbase.example.com?x=1", // 쿼리
                "stowbase.example.com#top", // 프래그먼트
                "user@stowbase.example.com", // userinfo
                "[::1]:8080", // IPv6 는 범위 밖
                "stowbase example.com",
                "stowbase.example.com:80:90",
            })
    void rejectsMalformed(String input) {
        assertThatThrownBy(() -> BaseDomainAddress.parse(input))
                .isInstanceOf(ApiRuntimeException.class)
                .satisfies(e -> assertThat(((ApiRuntimeException) e).getCode())
                        .isEqualTo(BaseDomainErrorCode.INVALID_BASE_DOMAIN));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    void rejectsBlank(String input) {
        assertThatThrownBy(() -> BaseDomainAddress.parse(input)).isInstanceOf(ApiRuntimeException.class);
    }

    @Test
    @DisplayName("display 는 저장된 그대로 [scheme://]host[:port]")
    void display() {
        assertThat(BaseDomainAddress.parse("https://stowbase.example.com:8443").display())
                .isEqualTo("https://stowbase.example.com:8443");
        assertThat(BaseDomainAddress.parse("192.168.0.10:8080").display()).isEqualTo("192.168.0.10:8080");
        assertThat(BaseDomainAddress.parse("https://stowbase.example.com:443").display())
                .isEqualTo("https://stowbase.example.com");
        assertThat(BaseDomainAddress.parse("stowbase.example.com:80").display())
                .isEqualTo("http://stowbase.example.com");
        assertThat(BaseDomainAddress.display(null, null, null)).isNull();
    }
}
