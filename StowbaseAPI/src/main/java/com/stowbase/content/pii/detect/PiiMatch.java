package com.stowbase.content.pii.detect;

import com.stowbase.drive.resource.insight.PiiType;

/** 찾은 자리 — 값은 들고 다니지 않는다. start·end 는 검사한 텍스트 기준 */
public record PiiMatch(PiiType type, int start, int end) {

    PiiMatch shift(int offset) {
        return new PiiMatch(type, start + offset, end + offset);
    }

    boolean overlaps(PiiMatch other) {
        return start < other.end && other.start < end;
    }
}
