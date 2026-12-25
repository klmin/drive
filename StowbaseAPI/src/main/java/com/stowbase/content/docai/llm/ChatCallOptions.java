package com.stowbase.content.docai.llm;

import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.openai.OpenAiChatOptions;

/**
 * 호출별 LLM 옵션 — 모델의 기본 옵션(설정한 모델명 등)을 복사해 호출마다 다른 값만 바꾼다.
 * <p>
 * {@code ChatOptions.builder()} 로 만든 범용 옵션은 제공자 모델이 거부한다(OpenAI 는 OpenAiChatOptions 로 캐스팅하다 실패).
 * 기본 옵션을 mutate 하면 제공자별 타입이 유지된다.
 * <p>
 * OpenAI 는 모델 세대마다 받는 인자가 달라 여기서 맞춘다(2026-12 실측):
 * <ul>
 *   <li>출력 상한은 {@code max_completion_tokens} — gpt-5.x 는 {@code max_tokens} 를 거부하고, gpt-4.x 는 둘 다 받는다</li>
 *   <li>{@code temperature} 는 추론을 끈 모델만 받는다 — 추론 모델(gpt-5.5 기본 등)은 기본값 1 외에는 400.
 *       설정한 추론 강도(spring.ai.openai.chat.options.reasoning-effort)가 비었거나 none 일 때만 보낸다</li>
 *   <li>{@code reasoning_effort} 는 gpt-4.x 가 거부한다 — 빈 설정은 보내지 않는다</li>
 * </ul>
 */
public final class ChatCallOptions {

    /** 추론을 끈 강도 — 이때는 temperature 를 받는다 */
    private static final String NO_REASONING = "none";

    private ChatCallOptions() {}

    public static ChatOptions of(ChatModel model, int maxTokens, double temperature) {
        return builder(model, null, null, maxTokens, temperature).build();
    }

    /** 스트리밍 호출용 — OpenAI 는 따로 청해야 마지막 조각에 토큰 수를 준다 */
    public static ChatOptions streaming(ChatModel model, int maxTokens, double temperature) {
        ChatOptions options = of(model, maxTokens, temperature);
        return options instanceof OpenAiChatOptions openAi
                ? openAi.mutate().streamUsage(true).build()
                : options;
    }

    /**
     * 도구 등을 더 정할 호출용(라우터).
     *
     * @param modelName       다른 모델로 부를 때 — 비면 설정한 기본 모델과 그 추론 강도
     * @param reasoningEffort modelName 을 줄 때 그 모델의 추론 강도(비면 보내지 않음). 기본 모델의 강도는 세대가 다를 수 있어 물려받지 않는다
     */
    public static ChatOptions.Builder<?> builder(
            ChatModel model, String modelName, String reasoningEffort, int maxTokens, double temperature) {
        ChatOptions defaults = model.getOptions();
        String name = blankToNull(modelName);
        if (defaults instanceof OpenAiChatOptions openAi) {
            String effort = blankToNull(name == null ? openAi.getReasoningEffort() : reasoningEffort);
            boolean reasoning = effort != null && !NO_REASONING.equals(effort);
            var builder = openAi.mutate()
                    .maxTokens(null)
                    .maxCompletionTokens(maxTokens)
                    .reasoningEffort(effort)
                    .temperature(reasoning ? null : temperature);
            return name == null ? builder : builder.model(name);
        }
        var builder = defaults.mutate().maxTokens(maxTokens).temperature(temperature);
        return name == null ? builder : builder.model(name);
    }

    /** 출력 상한에 걸려 잘린 응답 — 추론 토큰도 상한을 먹는다(추론 강도를 켰을 때) */
    public static boolean truncated(ChatResponse response) {
        return response.getResult() != null
                && "length".equalsIgnoreCase(response.getResult().getMetadata().getFinishReason());
    }

    /** 끝난 이유가 온 응답(조각) — 스트리밍에서 답이 끝까지 왔는지 */
    public static boolean finished(ChatResponse response) {
        return response.getResult() != null
                && blankToNull(response.getResult().getMetadata().getFinishReason()) != null;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
