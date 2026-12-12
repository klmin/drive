package com.thinkfree.drive.docai.llm;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.openai.OpenAiChatOptions;

import static org.assertj.core.api.Assertions.assertThat;

class ChatCallOptionsTest {

    @Test
    void 제공자_옵션_타입과_설정한_모델명을_유지하고_호출별_값만_바꾼다() {
        // OpenAiChatModel 은 OpenAiChatOptions 가 아니면 ClassCastException — 범용 ChatOptions.builder() 로 만들면 실호출이 깨진다
        ChatModel model = new ChatModel() {
            @Override
            public ChatResponse call(Prompt prompt) {
                throw new UnsupportedOperationException();
            }

            @Override
            public ChatOptions getDefaultOptions() {
                return OpenAiChatOptions.builder().model("gpt-4.1-mini").build();
            }
        };

        ChatOptions options = ChatCallOptions.of(model, 500, 0.1);

        assertThat(options).isInstanceOf(OpenAiChatOptions.class);
        assertThat(options.getModel()).isEqualTo("gpt-4.1-mini");
        assertThat(options.getMaxTokens()).isEqualTo(500);
        assertThat(options.getTemperature()).isEqualTo(0.1);
    }
}
