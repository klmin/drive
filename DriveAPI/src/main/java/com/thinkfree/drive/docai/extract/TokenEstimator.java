package com.thinkfree.drive.docai.extract;

/**
 * 토큰 수 추정 — 토크나이저 의존 없이 청크 크기·요약 입력 상한을 정하는 용도(정확한 과금 계산이 아니다).
 * BPE 계열 기준 영문·숫자는 약 4글자 = 1토큰, 한글·한자 등 비ASCII 는 1글자 ≈ 1토큰으로 잡는다(한국어는 보수적으로 크게).
 */
public final class TokenEstimator {

    private TokenEstimator() {
    }

    /** 글자 하나의 추정 토큰(4분의 1 단위) */
    static int quarterTokens(char c) {
        if (c < 0x80) {
            return Character.isWhitespace(c) ? 0 : 1;
        }
        return 4;
    }

    public static int estimate(CharSequence text) {
        return estimate(text, 0, text.length());
    }

    public static int estimate(CharSequence text, int start, int end) {
        long quarters = 0;
        for (int i = start; i < end; i++) {
            quarters += quarterTokens(text.charAt(i));
        }
        return (int) ((quarters + 3) / 4);
    }
}
