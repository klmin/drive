package com.thinkfree.drive.docai.extract;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.thinkfree.drive.docai.config.DocumentAiProperty;
import com.thinkfree.drive.docai.metrics.DocumentAiMetrics;
import com.thinkfree.drive.docai.model.DocumentIndexStatus;
import com.thinkfree.drive.docai.repository.DocumentRepository;
import com.thinkfree.drive.docai.source.DocumentSource;
import com.thinkfree.drive.docai.source.DocumentSourceReader;
import com.thinkfree.drive.docai.tenant.DocumentAiTenantPolicy;
import com.thinkfree.drive.malware.exception.MalwareBlockedException;
import com.thinkfree.drive.outbox.service.OutboxAppender;
import com.thinkfree.drive.resource.enums.ResourceType;
import com.thinkfree.drive.storage.service.StorageService;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.unit.DataSize;

class DocumentExtractionServiceTest {

    private final DocumentSourceReader sourceReader = mock(DocumentSourceReader.class);
    private final DocumentRepository documentRepository = mock(DocumentRepository.class);
    private final DocumentAiTenantPolicy tenantPolicy = mock(DocumentAiTenantPolicy.class);
    private final StorageService storage = mock(StorageService.class);
    private final TextExtractor textExtractor = mock(TextExtractor.class);
    private final TransactionTemplate tx = mock(TransactionTemplate.class);
    private final DocumentExtractionService service = new DocumentExtractionService(
            sourceReader,
            documentRepository,
            tenantPolicy,
            storage,
            textExtractor,
            mock(Chunker.class),
            mock(OutboxAppender.class),
            tx,
            new DocumentAiProperty.Extract(DataSize.ofMegabytes(1), 1000, Duration.ofSeconds(1), Set.of("pdf")),
            new DocumentAiMetrics(new SimpleMeterRegistry()));

    @Test
    @SuppressWarnings("unchecked")
    void 악성코드_안전망에_막힌_파일은_파서에_넣지_않고_FAILED_MALWARE_로_남긴다() {
        var source = new DocumentSource(
                1,
                2,
                1,
                ResourceType.FILE,
                "a.pdf",
                "pdf",
                "application/pdf",
                10,
                "key",
                1,
                false,
                List.of(),
                Instant.now());
        when(sourceReader.find(1, 2)).thenReturn(Optional.of(source));
        when(tenantPolicy.needsText(1)).thenReturn(true);
        when(documentRepository.findIndex(1, 2)).thenReturn(Optional.empty());
        when(storage.getFileData("key")).thenThrow(MalwareBlockedException.detected(List.of("key")));
        when(tx.execute(any()))
                .thenAnswer(inv -> ((TransactionCallback<Object>) inv.getArgument(0)).doInTransaction(null));

        assertThat(service.extract(1, 2, Instant.now())).isEqualTo(DocumentExtractionService.Outcome.UNAVAILABLE);
        verify(documentRepository)
                .saveUnavailable(any(), eq(DocumentIndexStatus.FAILED), eq(DocumentExtractionService.MALWARE), eq(1));
        verifyNoInteractions(textExtractor);
    }
}
