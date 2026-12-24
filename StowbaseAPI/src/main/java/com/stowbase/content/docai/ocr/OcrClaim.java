package com.stowbase.content.docai.ocr;

import java.time.Instant;

/**
 * 워커가 점유한 파일 하나.
 *
 * @param contentKey  읽기를 요청한 내용
 * @param attempt     끝을 보지 못한 시도 수(이번 포함)
 * @param requestedAt 읽기를 요청한 시각
 * @param retried     전에도 집었던 파일인지
 */
public record OcrClaim(
        int userSeq, long resourceSeq, String contentKey, int attempt, Instant requestedAt, boolean retried) {}
