package com.thinkfree.drive.docai.extract;

/**
 * 청크 한 개(tb_document_chunk 행).
 *
 * @param charStart 전체 본문에서 시작(포함)
 * @param charEnd   전체 본문에서 끝(미포함)
 * @param pageNo    시작 페이지(1부터), 페이지가 없는 형식은 null
 */
public record DocumentChunk(int chunkNo, String content, int charStart, int charEnd, Integer pageNo, int tokenCount) {
}
