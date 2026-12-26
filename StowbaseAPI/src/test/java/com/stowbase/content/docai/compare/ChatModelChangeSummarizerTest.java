package com.stowbase.content.docai.compare;

import static org.assertj.core.api.Assertions.assertThat;

import com.stowbase.content.docai.compare.TextChange.Segment;
import com.stowbase.content.docai.compare.TextChange.Type;
import com.stowbase.content.docai.config.DocumentAiProperty;
import com.stowbase.content.docai.metrics.DocumentAiMetrics;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;

class ChatModelChangeSummarizerTest {

    private final List<String> sent = new ArrayList<>();
    private final ChatModel model = prompt -> {
        sent.add(prompt.getUserMessage().getText());
        return new ChatResponse(List.of(new Generation(new AssistantMessage(" 금액이 바뀌었다. "))));
    };

    @Test
    void 바뀐_곳만_지운_글과_더한_글을_가려_보낸다() {
        var result = summarizer(1000).summarize("계약서.docx", List.of(change("금액은 ", "100만원", "200만원")));

        assertThat(sent)
                .containsExactly("File name: 계약서.docx\n<changes>\n<change>금액은 [-100만원-]{+200만원+}</change>\n</changes>");
        assertThat(result).isEqualTo(new ChangeSummarizer.Result("금액이 바뀌었다.", false));
    }

    /** 비교기는 줄바꿈을 앞 낱말에 붙인다 — 줄 끝이 바뀌면 뒤 글이 곧바로 다음 줄에서 시작한다 */
    @ParameterizedTest
    @CsvSource(quoteCharacter = '"', textBlock = """
            제1조/금액 100만원 이다/제2조, 제1조/금액 200만원 이다/제2조, 제1조/금액 [-100만원 -]{+200만원 +}이다
            제1조/금액 100만원/제2조, 제1조/금액 200만원/제2조, 제1조/금액 [-100만원/-]{+200만원/+}
            제1조/제3조, 제1조/제2조/제3조, 제1조/{+제2조/+}
            제1조/제2조/제3조, 제1조/제3조, 제1조/[-제2조/-]
            제1조/금액/제2조, 제1조/대금 지급/제2조, 제1조/[-금액/-]{+대금 지급/+}
            """)
    void 바뀐_곳_뒤의_다음_줄은_보내지_않는다(String before, String after, String expected) {
        var changes = new TextComparer(80, 1000)
                .compare(before.replace('/', '\n'), after.replace('/', '\n'))
                .changes();

        summarizer(1000).summarize("a.txt", changes);

        assertThat(sent.getFirst()).contains("<change>" + expected.replace('/', '\n') + "</change>");
    }

    @Test
    void 상한을_넘는_뒤쪽_변경은_빼고_일부만_요약했다고_알린다() {
        var result =
                summarizer(60).summarize("a.txt", List.of(change("가", "나", "다"), change("라", "마".repeat(60), "바")));

        assertThat(sent.getFirst()).contains("[-나-]{+다+}").doesNotContain("마");
        assertThat(result.partial()).isTrue();
    }

    @Test
    void 첫_변경부터_상한을_넘으면_지운_글과_더한_글을_모두_앞부분만_보낸다() {
        var result = summarizer(31).summarize("a.txt", List.of(change("앞", "가".repeat(90), "😀".repeat(90))));

        // 조각마다 10자. 이모지는 두 자리라 반으로 자르지 않는다
        assertThat(sent.getFirst()).contains("[-" + "가".repeat(10) + "…-]{+" + "😀".repeat(5) + "…+}");
        assertThat(result.partial()).isTrue();
    }

    @Test
    void 이모지가_상한에_걸치면_그_글자를_뺀다() {
        summarizer(33).summarize("a.txt", List.of(change("앞", "가".repeat(90), "😀".repeat(90))));

        assertThat(sent.getFirst()).contains("{+" + "😀".repeat(5) + "…+}");
    }

    private ChatModelChangeSummarizer summarizer(int maxInputTokens) {
        return new ChatModelChangeSummarizer(
                model,
                new DocumentAiProperty.Summary(maxInputTokens, 500),
                new DocumentAiMetrics(new SimpleMeterRegistry()));
    }

    private static TextChange change(String equal, String deleted, String inserted) {
        return new TextChange(List.of(
                new Segment(Type.EQUAL, equal),
                new Segment(Type.DELETED, deleted),
                new Segment(Type.INSERTED, inserted)));
    }
}
