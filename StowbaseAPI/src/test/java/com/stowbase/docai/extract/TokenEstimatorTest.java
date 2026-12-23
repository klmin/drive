package com.thinkfree.drive.docai.extract;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TokenEstimatorTest {

    @Test
    void 영문은_4글자당_1토큰_공백은_0_비ASCII는_글자당_1토큰() {
        assertThat(TokenEstimator.estimate("abcd efgh")).isEqualTo(2);
        assertThat(TokenEstimator.estimate("abc")).isEqualTo(1);      // 올림
        assertThat(TokenEstimator.estimate("한국어")).isEqualTo(3);
        assertThat(TokenEstimator.estimate("   ")).isZero();
    }
}
