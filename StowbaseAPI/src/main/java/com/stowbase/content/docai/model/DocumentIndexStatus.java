package com.stowbase.content.docai.model;

import java.util.EnumSet;
import java.util.Set;

/** 파일별 추출·색인 상태(tb_document_index.status) */
public enum DocumentIndexStatus {
    /** 이미지·스캔 PDF — OCR 차례를 기다린다 */
    PENDING,
    /** 본문 추출·청크 저장 완료 — 색인 대기 */
    EXTRACTED,
    /** 검색 색인 완료 */
    INDEXED,
    /** 추출 실패(파싱 오류·시간 초과·빈 본문) — fail_reason */
    FAILED,
    /** 지원하지 않는 형식 */
    UNSUPPORTED,
    /** 크기 상한 초과 */
    TOO_LARGE;

    /** 추출 본문(청크)이 PG 에 있는 상태 — 색인·요약 재료가 있다 */
    public static final Set<DocumentIndexStatus> HAS_CHUNKS = EnumSet.of(EXTRACTED, INDEXED);

    public boolean hasChunks() {
        return HAS_CHUNKS.contains(this);
    }
}
