package com.stowbase.content.docai.summary;

/** 요약 화면 상태 */
public enum SummaryStatus {
    /** 현재 내용의 요약이 있다 */
    READY,
    /** 아직 만들지 않았다 — 요청하면 만든다 */
    NOT_GENERATED,
    /** 이미지·스캔본의 글자를 읽는 중 — 끝난 뒤 다시 요청하면 만든다 */
    RECOGNIZING,
    /** 지원하지 않는 형식 */
    UNSUPPORTED,
    /** 크기 상한 초과 */
    TOO_LARGE,
    /** 본문을 꺼내지 못했다(손상·암호·스캔본 등) */
    EXTRACTION_FAILED
}
