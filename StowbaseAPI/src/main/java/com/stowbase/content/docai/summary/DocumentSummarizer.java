package com.stowbase.content.docai.summary;

import java.util.List;

/** 본문 → 요약 포트. 구현: Spring AI ChatModel(LLM), 로컬 발췌(외부 호출 없음 — 개발·부하 측정용) */
public interface DocumentSummarizer {

    /**
     * @param fileName 파일 이름 — 문맥 힌트
     * @param chunks   본문 청크(순서대로, 겹침 포함)
     */
    SummaryResult summarize(String fileName, List<String> chunks);

    /** 프롬프트가 바뀌면 올린다 — 캐시된 요약과 구분 */
    String promptVersion();
}
