package com.stowbase.content.docai.index;

/** 색인할 청크 — 본문 + 벡터(임베딩 제공자가 없으면 null — 키워드 검색만) */
public record IndexedChunk(int chunkNo, String content, Integer pageNo, float[] embedding) {}
