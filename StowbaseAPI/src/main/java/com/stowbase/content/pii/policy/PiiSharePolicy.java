package com.stowbase.content.pii.policy;

import java.util.Arrays;

/**
 * 고위험(HIGH) 민감정보가 든 파일을 회사 밖(전체 공개 링크·다른 테넌트 사용자)으로 공유할 때의 테넌트 정책.
 */
public enum PiiSharePolicy {
    /** 묻지 않는다 */
    OFF,
    /** 확인을 받고 허용한다(기본) — 확인하고 공유하면 감사 로그를 남긴다 */
    WARN,
    /** 막는다 */
    BLOCK;

    /** 저장된 값 — 없거나 알 수 없으면 기본(WARN) */
    public static PiiSharePolicy parse(String value) {
        return Arrays.stream(values())
                .filter(p -> p.name().equalsIgnoreCase(value))
                .findFirst()
                .orElse(WARN);
    }
}
