package com.thinkfree.drive.docai.summary;

/** LLM 요약 결과 — 토큰은 과금·지표용(모를 때 0) */
public record SummaryResult(String summary, String model, int inputTokens, int outputTokens) {
}
