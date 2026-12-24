package com.stowbase.content.docai.qa;

public enum QaStatus {
    /** 근거를 찾아 답했다 */
    ANSWERED,
    /** 볼 수 있는 문서에서 근거를 찾지 못했다 — LLM 을 부르지 않는다 */
    NO_SOURCES,
    /** 질문 범위의 리소스를 모두 볼 수 없게 됐다(공유 해제·삭제) — 검색도 LLM 도 부르지 않는다 */
    SCOPE_UNAVAILABLE,
    /** AI 어시스턴트 찾기 — 답변 대신 파일 목록(ai-assistant-nl-search.md). 묻기(Q&A)에서는 나오지 않는다 */
    FILES
}
