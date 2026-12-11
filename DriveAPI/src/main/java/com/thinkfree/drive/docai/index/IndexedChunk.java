package com.thinkfree.drive.docai.index;

/** 색인할 청크 — 본문 + 벡터 */
public record IndexedChunk(int chunkNo, String content, Integer pageNo, float[] embedding) {
}
