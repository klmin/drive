package com.stowbase.content.pii.policy;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

@DisplayName("민감정보 공유 정책 — 저장된 값 읽기")
class PiiSharePolicyTest {

    @ParameterizedTest
    @EnumSource
    @DisplayName("저장한 이름 그대로 읽는다")
    void roundTrip(PiiSharePolicy policy) {
        assertThat(PiiSharePolicy.parse(policy.name())).isEqualTo(policy);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "UNKNOWN"})
    @DisplayName("행이 없거나 모르는 값이면 OFF 가 아니라 WARN")
    void fallsBackToWarn(String value) {
        assertThat(PiiSharePolicy.parse(value)).isEqualTo(PiiSharePolicy.WARN);
    }

    @Test
    @DisplayName("대소문자는 가리지 않는다")
    void ignoresCase() {
        assertThat(PiiSharePolicy.parse("block")).isEqualTo(PiiSharePolicy.BLOCK);
    }
}
