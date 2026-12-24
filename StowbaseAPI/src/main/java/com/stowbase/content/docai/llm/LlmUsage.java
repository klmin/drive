package com.stowbase.content.docai.llm;

import java.util.Objects;
import org.springframework.ai.chat.model.ChatResponse;

/** LLM 토큰 사용량 — 한 턴에 여러 번 부르면(재작성 + 답변) 더한다 */
public record LlmUsage(int inputTokens, int outputTokens) {

    public static final LlmUsage NONE = new LlmUsage(0, 0);

    public static LlmUsage of(ChatResponse response) {
        var usage = response.getMetadata().getUsage();
        if (usage == null) {
            return NONE;
        }
        return new LlmUsage(
                Objects.requireNonNullElse(usage.getPromptTokens(), 0),
                Objects.requireNonNullElse(usage.getCompletionTokens(), 0));
    }

    public LlmUsage plus(LlmUsage other) {
        return new LlmUsage(inputTokens + other.inputTokens, outputTokens + other.outputTokens);
    }
}
