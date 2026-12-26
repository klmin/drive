package com.stowbase.content.docai.llm;

import com.stowbase.content.docai.metrics.DocumentAiMetrics;
import java.util.List;
import java.util.Objects;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;

/**
 * 지시 하나와 자료 하나를 보내 글을 받는 호출 — 지표를 남기고, 비었거나 잘린 답은 실패로 다룬다.
 *
 * @param type 지표에 남기는 호출 종류
 */
public record ChatTextCall(ChatModel chatModel, DocumentAiMetrics metrics, String type, int maxOutputTokens) {

    private static final double TEMPERATURE = 0.2;

    public record Result(String text, String model, int inputTokens, int outputTokens) {}

    public Result call(String system, String user) {
        var options = ChatCallOptions.of(chatModel, maxOutputTokens, TEMPERATURE);
        ChatResponse response;
        try {
            response = chatModel.call(new Prompt(List.of(new SystemMessage(system), new UserMessage(user)), options));
        } catch (RuntimeException e) {
            metrics.llmFailed(type, e);
            throw e;
        }
        var usage = response.getMetadata().getUsage();
        int input = usage == null ? 0 : Objects.requireNonNullElse(usage.getPromptTokens(), 0);
        int output = usage == null ? 0 : Objects.requireNonNullElse(usage.getCompletionTokens(), 0);
        metrics.llmCalled(type, input, output);
        String text = response.getResult() == null
                ? null
                : response.getResult().getOutput().getText();
        if (text == null || text.isBlank() || ChatCallOptions.truncated(response)) {
            throw new IllegalStateException((text == null || text.isBlank() ? "empty" : "truncated") + " " + type
                    + " from model " + response.getMetadata().getModel());
        }
        return new Result(text.strip(), response.getMetadata().getModel(), input, output);
    }
}
