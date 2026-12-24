package com.stowbase.content.docai.summary;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.stowbase.content.docai.config.DocumentAiProperty;
import com.stowbase.content.docai.metrics.DocumentAiMetrics;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.metadata.ChatGenerationMetadata;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.DefaultUsage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;

class ChatModelSummarizerTest {

    private final List<Prompt> prompts = new ArrayList<>();
    /** 이 번째 호출부터 출력 상한에 걸려 잘린다(finish_reason=length) */
    private int truncateFrom = Integer.MAX_VALUE;

    private final ChatModel model = prompt -> {
        prompts.add(prompt);
        var metadata = ChatResponseMetadata.builder()
                .model("test-model")
                .usage(new DefaultUsage(100, 10))
                .build();
        String finishReason = prompts.size() >= truncateFrom ? "length" : "stop";
        return new ChatResponse(
                List.of(new Generation(
                        new AssistantMessage("summary " + prompts.size()),
                        ChatGenerationMetadata.builder()
                                .finishReason(finishReason)
                                .build())),
                metadata);
    };

    @Test
    void 잘린_요약은_저장하지_않게_실패로_다룬다() {
        // 요약은 저장돼 다시 요약할 때까지 남는다 — 반쯤 잘린 요약을 캐시하지 않는다
        truncateFrom = 1;
        var single = new ChatModelSummarizer(model, new DocumentAiProperty.Summary(1000, 500), metrics());
        assertThatThrownBy(() -> single.summarize("a.docx", List.of("첫 부분")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("truncated");

        // 부분 요약 하나만 잘려도 합친 결과가 빠진 내용을 모른 채 완결된 척한다 — 전체를 실패로
        prompts.clear();
        truncateFrom = 2;
        var mapReduce = new ChatModelSummarizer(model, new DocumentAiProperty.Summary(5, 500), metrics());
        assertThatThrownBy(() -> mapReduce.summarize("big.pdf", List.of("가나다라", "마바사아", "자차카타")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("truncated");
        assertThat(prompts).hasSize(2);
    }

    @Test
    void 입력_상한_안이면_한_번에_요약한다() {
        var summarizer = new ChatModelSummarizer(model, new DocumentAiProperty.Summary(1000, 500), metrics());

        SummaryResult result = summarizer.summarize("a.docx", List.of("첫 부분", "둘째 부분"));

        assertThat(prompts).hasSize(1);
        assertThat(prompts.getFirst().getUserMessage().getText())
                .contains("File name: a.docx", "<document>", "첫 부분\n\n둘째 부분");
        assertThat(result).isEqualTo(new SummaryResult("summary 1", "test-model", 100, 10));
    }

    @Test
    void 입력_상한을_넘으면_묶음별_요약_뒤_합친다() {
        var summarizer = new ChatModelSummarizer(model, new DocumentAiProperty.Summary(5, 500), metrics());

        SummaryResult result = summarizer.summarize("big.pdf", List.of("가나다라", "마바사아", "자차카타")); // 청크당 4토큰 → 묶음 3개

        assertThat(prompts).hasSize(4); // 부분 3 + 합치기 1
        assertThat(prompts.getLast().getUserMessage().getText()).contains("summary 1", "summary 2", "summary 3");
        assertThat(result.summary()).isEqualTo("summary 4");
        assertThat(result.inputTokens()).isEqualTo(400);
        assertThat(result.outputTokens()).isEqualTo(40);
    }

    @Test
    void 묶음은_토큰_상한을_넘지_않게_청크를_모은다() {
        List<String> chunks = List.of("가나", "다라", "마바"); // 청크당 2토큰

        assertThat(ChatModelSummarizer.group(chunks, 3)).hasSize(3);
        assertThat(ChatModelSummarizer.group(chunks, 4)).containsExactly(List.of("가나", "다라"), List.of("마바"));
        assertThat(ChatModelSummarizer.group(List.of("가나다라마"), 2)).hasSize(1); // 상한보다 큰 청크도 하나로
        assertThat(ChatModelSummarizer.group(List.of(), 3)).isEmpty();
    }

    private static DocumentAiMetrics metrics() {
        return new DocumentAiMetrics(new SimpleMeterRegistry());
    }
}
