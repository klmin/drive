package com.thinkfree.drive.pii.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 민감정보 탐지(docs/design/pii-detection.md). 파이프라인은 문서 AI 것을 쓴다 — 서버 스위치는 drive.document.enabled.
 *
 * @param lowThreshold 휴대전화·이메일 합계가 이만큼 이상이면 LOW(연락처 명단 등)
 * @param concurrency  컨슈머 동시성 — 정규식만 돌려 가볍다
 */
@ConfigurationProperties("drive.pii")
public record PiiProperty(
        @DefaultValue("20") int lowThreshold,
        @DefaultValue("2") int concurrency
) {
}
