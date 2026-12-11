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
}
