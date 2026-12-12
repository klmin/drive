package com.thinkfree.drive.docai.llm;

import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.ChatOptions;

/**
 * 호출별 LLM 옵션 — 모델의 기본 옵션(설정한 모델명 등)을 복사해 호출마다 다른 값만 바꾼다.
 * <p>
 * {@code ChatOptions.builder()} 로 만든 범용 옵션은 제공자 모델이 거부한다(OpenAI 는 OpenAiChatOptions 로 캐스팅하다 실패).
 * 기본 옵션을 mutate 하면 제공자별 타입이 유지된다.
 */
public final class ChatCallOptions {

    private ChatCallOptions() {
    }

    public static ChatOptions of(ChatModel model, int maxTokens, double temperature) {
        return model.getDefaultOptions().mutate().maxTokens(maxTokens).temperature(temperature).build();
    }
}
