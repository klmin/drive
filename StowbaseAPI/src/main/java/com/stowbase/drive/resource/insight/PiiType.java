package com.stowbase.drive.resource.insight;

/**
 * 탐지 유형 — 선언 순서가 우선순위다. 같은 자리를 두 유형이 잡으면 앞의 것만 남긴다
 * (예: 하이픈 없는 13자리는 주민등록번호가 카드번호보다 먼저).
 */
public enum PiiType {
    RRN(PiiLevel.HIGH),
    FRN(PiiLevel.HIGH),
    DRIVER(PiiLevel.HIGH),
    PASSPORT(PiiLevel.HIGH),
    CARD(PiiLevel.HIGH),
    ACCOUNT(PiiLevel.HIGH),
    PHONE(PiiLevel.LOW),
    EMAIL(PiiLevel.LOW);

    private final PiiLevel level;

    PiiType(PiiLevel level) {
        this.level = level;
    }

    public PiiLevel level() {
        return level;
    }
}
