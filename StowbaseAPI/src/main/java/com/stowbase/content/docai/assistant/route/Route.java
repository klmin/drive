package com.stowbase.content.docai.assistant.route;

import com.stowbase.content.docai.assistant.search.SearchFilesArgs;
import com.stowbase.content.docai.llm.LlmUsage;

/** 라우터가 고른 일 — 찾기(파일 목록) 또는 묻기(근거로 답변). 실행은 서버가 한다 */
public sealed interface Route {

    LlmUsage usage();

    /** @param model 라우터 모델(없으면 null) */
    String model();

    record Search(SearchFilesArgs args, LlmUsage usage, String model) implements Route {}

    /**
     * @param question          앞선 대화 없이 이해되는 질문 — 검색에 쓴다(답변은 원래 질문과 대화로)
     * @param onPreviousResults 직전 찾기 결과에 대한 질문("그중에 제일 비싼 게 얼마야?") — 그 파일들을 근거 범위로
     */
    record Ask(String question, boolean onPreviousResults, LlmUsage usage, String model) implements Route {

        public Ask(String question, LlmUsage usage, String model) {
            this(question, false, usage, model);
        }
    }
}
