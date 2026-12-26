package com.stowbase.content.docai.summary;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.stowbase.content.docai.extract.DocumentChunk;
import com.stowbase.content.docai.extract.DocumentExtractionService;
import com.stowbase.content.docai.model.DocumentIndexState;
import com.stowbase.content.docai.model.DocumentIndexStatus;
import com.stowbase.content.docai.repository.DocumentRepository;
import com.stowbase.content.docai.source.DocumentSource;
import com.stowbase.content.docai.source.DocumentSourceReader;
import com.stowbase.content.docai.source.LiveFileFinder;
import com.stowbase.drive.resource.enums.ResourceType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionTemplate;

class DocumentSummaryServiceTest {

    @Test
    void OCR_을_기다리는_파일은_본문을_다시_꺼내지_않고_읽는_중이라고_알린다() {
        var source = new DocumentSource(
                1, 2, 1, ResourceType.FILE, "a.png", "png", "image/png", 10, "key", 1, false, List.of(), Instant.now());
        var finder = mock(LiveFileFinder.class);
        var repository = mock(DocumentRepository.class);
        var extraction = mock(DocumentExtractionService.class);
        when(finder.require(1, 2)).thenReturn(source);
        when(repository.findIndex(1, 2))
                .thenReturn(Optional.of(new DocumentIndexState(
                        1,
                        2,
                        1,
                        "key",
                        DocumentIndexStatus.PENDING,
                        0,
                        0,
                        false,
                        null,
                        null,
                        1,
                        DocumentIndexState.TEXT_FORMAT,
                        List.of())));
        var service = new DocumentSummaryService(
                mock(DocumentSourceReader.class),
                finder,
                repository,
                extraction,
                mock(DocumentSummarizer.class),
                mock(TransactionTemplate.class));

        assertThat(service.find(1, 2).status()).isEqualTo(SummaryStatus.RECOGNIZING);
        assertThat(service.generate(1, 2, 1).status()).isEqualTo(SummaryStatus.RECOGNIZING);
        verifyNoInteractions(extraction);
    }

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
