package com.stowbase.content.docai.similar;

/** 유사 문서 화면 상태 */
public enum SimilarStatus {
    /** 찾았다(0건일 수 있다 — 하한보다 비슷한 문서가 없다) */
    READY,
    /** 아직 색인 전 — 업로드 직후이거나 유사 문서 도입 전에 색인된 파일(백필이 채운다) */
    NOT_INDEXED,
    /** 지원하지 않는 형식 */
    UNSUPPORTED,
    /** 크기 상한 초과 */
    TOO_LARGE,
    /** 본문을 꺼내지 못했다(손상·암호·스캔본 등) */
    EXTRACTION_FAILED
}
