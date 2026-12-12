package com.thinkfree.drive.docai.model;

/** tb_document_index 한 행 */
public record DocumentIndexState(
        int userSeq,
        long resourceSeq,
        int versionNumber,
        String contentKey,
        DocumentIndexStatus status,
        int textLength,
        int chunkCount,
        boolean truncated,
        String embeddingModel,
        String failReason,
        int attempt
) {

    /** 지금 내용(key)을 이미 처리했는지 — 결과가 성공이든 실패든 같은 내용이면 다시 하지 않는다 */
    public boolean processed(String currentKey) {
        return contentKey.equals(currentKey) && status != DocumentIndexStatus.PENDING;
    }

    /**
     * 지금 내용(key)의 청크가 있다(EXTRACTED·INDEXED) — 추출은 끝났고 색인 여부는 색인기가 판단한다.
     * 색인 단계가 DLQ 로 빠진 문서(EXTRACTED)와 색인 형식이 바뀐 문서(INDEXED)를 백필로 다시 색인하는 경로다
     */
    public boolean hasChunksOf(String currentKey) {
        return contentKey.equals(currentKey) && status.hasChunks();
    }
}
