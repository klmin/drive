package com.thinkfree.drive.docai.summary;

import static org.assertj.core.api.Assertions.assertThat;

import com.thinkfree.drive.docai.extract.DocumentChunk;
import java.util.List;
import org.junit.jupiter.api.Test;

class DocumentSummaryServiceTest {

    @Test
    void 청크_겹침을_걷어_낸다() {
        String text = "first sentence. second sentence. third sentence.";
        var chunks = List.of(
                new DocumentChunk(0, text.substring(0, 32).strip(), 0, 32, null, 8),
                new DocumentChunk(1, text.substring(16).strip(), 16, text.length(), null, 8));

        assertThat(String.join(" ", DocumentSummaryService.withoutOverlap(chunks)))
                .isEqualTo(text);
    }

    @Test
    void 발췌_요약은_앞_문장들() {
        SummaryResult result = new ExtractiveSummarizer().summarize("a.txt", List.of("첫 문장입니다. 둘째 문장입니다.\n셋째 줄"));

        assertThat(result.summary()).isEqualTo("- 첫 문장입니다.\n- 둘째 문장입니다.\n- 셋째 줄");
        assertThat(result.model()).isEqualTo(ExtractiveSummarizer.MODEL);
    }
}
