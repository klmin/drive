package com.stowbase.content.docai.qa;

import com.stowbase.content.docai.llm.LlmUsage;
import java.util.List;

/**
 * @param searchQuestion 검색에 쓴 질문 — 후속 질문이면 재작성한 독립 질문, 아니면 질문 그대로
 * @param usage          이 질문에 쓴 LLM 토큰(재작성 + 답변)
 */
public record QaAnswer(
        QaStatus status, String answer, String model, List<QaSource> sources, String searchQuestion, LlmUsage usage) {

    public static QaAnswer noSources(String searchQuestion, LlmUsage usage) {
        return new QaAnswer(QaStatus.NO_SOURCES, null, null, List.of(), searchQuestion, usage);
    }

    public static QaAnswer scopeUnavailable(String question) {
        return new QaAnswer(QaStatus.SCOPE_UNAVAILABLE, null, null, List.of(), question, LlmUsage.NONE);
    }
}
