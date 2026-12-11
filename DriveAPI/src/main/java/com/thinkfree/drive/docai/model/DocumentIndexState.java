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

    /** 지금 내용의 청크는 있는데 색인이 안 됐다 — 색인 단계가 DLQ 로 빠지면 여기 머문다 */
    public boolean awaitingIndex(String currentKey) {
        return contentKey.equals(currentKey) && status == DocumentIndexStatus.EXTRACTED;
    }
}
