package com.stowbase.content.docai.compare;

import java.util.List;

/** 바뀐 곳들 → 바뀐 점 요약 포트. 구현: Spring AI ChatModel(LLM), 바뀐 글 그대로 보여 주기(외부 호출 없음 — 개발·측정용) */
@FunctionalInterface
public interface ChangeSummarizer {

    /** @param partial 바뀐 곳이 많아 앞쪽만 요약했는지 */
    record Result(String summary, boolean partial) {}

    Result summarize(String fileName, List<TextChange> changes);
}
