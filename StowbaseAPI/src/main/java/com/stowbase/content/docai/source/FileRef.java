package com.stowbase.content.docai.source;

/** 파일 식별(소유자 + seq) */
public record FileRef(int userSeq, long resourceSeq) {}
