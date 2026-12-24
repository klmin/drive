package com.stowbase.content.docai.summary;

import java.time.Instant;

/**
 * 저장된 요약(tb_document_summary) — 내용(content_key)별 캐시.
 *
 * @param contentKey 요약한 내용의 스토리지 key — 현재 key 와 다르면 옛 요약
 */
public record DocumentSummary(
        int userSeq,
        long resourceSeq,
        int versionNumber,
        String contentKey,
        String summary,
        String model,
        String promptVersion,
        int inputTokens,
        int outputTokens,
        int registerUserSeq,
        Instant registerDate) {}
