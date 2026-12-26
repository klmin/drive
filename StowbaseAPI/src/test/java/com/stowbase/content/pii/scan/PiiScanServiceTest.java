package com.stowbase.content.pii.scan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.stowbase.content.docai.extract.DocumentChunk;
import com.stowbase.content.docai.model.DocumentIndexState;
import com.stowbase.content.docai.model.DocumentIndexStatus;
import com.stowbase.content.docai.repository.DocumentRepository;
import com.stowbase.content.docai.source.DocumentSource;
import com.stowbase.content.docai.source.DocumentSourceReader;
import com.stowbase.content.pii.detect.PiiDetector;
import com.stowbase.content.pii.policy.PiiTenantPolicy;
import com.stowbase.content.pii.share.PiiExposureAlerts;
import com.stowbase.drive.resource.enums.ResourceType;
import com.stowbase.drive.resource.insight.PiiLevel;
import com.stowbase.drive.resource.insight.PiiType;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class PiiScanServiceTest {

    private static final int USER = 7;
    private static final long FILE = 100L;
    private static final String KEY = "key-1";

    private final DocumentSourceReader sourceReader = mock(DocumentSourceReader.class);
    private final DocumentRepository documentRepository = mock(DocumentRepository.class);
    private static final int CURRENT = PiiDetector.versionFor(DocumentIndexState.TEXT_FORMAT);

    private final PiiScanRepository scanRepository = mock(PiiScanRepository.class);
    private final PiiTenantPolicy tenantPolicy = mock(PiiTenantPolicy.class);
    private final PiiExposureAlerts exposureAlerts = mock(PiiExposureAlerts.class);
    private final PiiScanService service = new PiiScanService(
            sourceReader,
            documentRepository,
            scanRepository,
            tenantPolicy,
            PiiDetector.standard(),
            20,
            new PiiMetrics(new SimpleMeterRegistry()),
            exposureAlerts);

    @BeforeEach
    void setUp() {
        when(documentRepository.findIndex(USER, FILE))
                .thenReturn(Optional.of(state(DocumentIndexStatus.EXTRACTED, true)));
        when(sourceReader.find(USER, FILE)).thenReturn(Optional.of(source(KEY)));
        when(tenantPolicy.isEnabled(1)).thenReturn(true);
        when(scanRepository.find(KEY)).thenReturn(Optional.empty());
        when(documentRepository.findRawChunks(USER, FILE, 2))
                .thenReturn(List.of(
                        new DocumentChunk(0, "명단 홍길동 900101-1234568", 0, 20, 1, 10),
                        new DocumentChunk(1, "홍길동 900101-1234568 연락처 010-1234-5678", 10, 40, 2, 10))); // 앞 청크와 겹친다
    }

    @Test
    void savesCountsByContentKey_withoutValues() {
        assertThat(service.scan(USER, FILE)).isEqualTo(PiiScanService.Outcome.HIGH);

        var saved = ArgumentCaptor.forClass(PiiScan.class);
        verify(scanRepository).save(saved.capture());
        assertThat(saved.getValue().contentKey()).isEqualTo(KEY);
        assertThat(saved.getValue().level()).isEqualTo(PiiLevel.HIGH);
        assertThat(saved.getValue().counts())
                .containsExactlyInAnyOrderEntriesOf(Map.of(PiiType.RRN, 1, PiiType.PHONE, 1));
        assertThat(saved.getValue().firstPage()).isEqualTo(1);
        assertThat(saved.getValue().truncated()).isTrue();
        assertThat(saved.getValue().detectorVersion()).isEqualTo(CURRENT);
    }

    @Test
    void tenantDisabled_doesNotScan() {
        when(tenantPolicy.isEnabled(1)).thenReturn(false);

        assertThat(service.scan(USER, FILE)).isEqualTo(PiiScanService.Outcome.TENANT_DISABLED);
        verify(scanRepository, never()).save(any());
    }

    @Test
    void sameContentAndVersion_isSkipped() {
        when(scanRepository.find(KEY))
                .thenReturn(Optional.of(
                        new PiiScan(KEY, USER, FILE, PiiLevel.NONE, Map.of(), null, false, CURRENT, Instant.now())));

        assertThat(service.scan(USER, FILE)).isEqualTo(PiiScanService.Outcome.ALREADY_SCANNED);
        verify(scanRepository, never()).save(any());
    }

    @Test
    void 본문을_새_방식으로_다시_추출하면_다시_검사한다() {
        when(scanRepository.find(KEY))
                .thenReturn(Optional.of(new PiiScan(
                        KEY,
                        USER,
                        FILE,
                        PiiLevel.NONE,
                        Map.of(),
                        null,
                        false,
                        PiiDetector.versionFor(DocumentIndexState.TEXT_FORMAT - 1),
                        Instant.now())));

        assertThat(service.scan(USER, FILE)).isEqualTo(PiiScanService.Outcome.HIGH);
    }

    @Test
    void 글꼴이_깨져_OCR_을_기다리는_PDF_도_읽은_만큼_검사한다() {
        when(documentRepository.findIndex(USER, FILE))
                .thenReturn(Optional.of(state(DocumentIndexStatus.PENDING, true)));

        assertThat(service.scan(USER, FILE)).isEqualTo(PiiScanService.Outcome.HIGH);
    }

    @Test
    void newlyHigh_asksExposureAlerts() {
        assertThat(service.scan(USER, FILE)).isEqualTo(PiiScanService.Outcome.HIGH);

        verify(exposureAlerts).highFound(1, USER, FILE, "a.txt");
    }

    @Test
    void stillHighAfterDetectorUpgrade_doesNotAlertAgain() {
        when(scanRepository.find(KEY))
                .thenReturn(Optional.of(new PiiScan(
                        KEY, USER, FILE, PiiLevel.HIGH, Map.of(PiiType.RRN, 1), 1, false, CURRENT - 1, Instant.now())));

        assertThat(service.scan(USER, FILE)).isEqualTo(PiiScanService.Outcome.HIGH);
        verify(scanRepository).save(any());
        verifyNoInteractions(exposureAlerts);
    }

    @Test
    void notHigh_doesNotAlert() {
        when(documentRepository.findRawChunks(USER, FILE, 2))
                .thenReturn(List.of(new DocumentChunk(0, "연락처 010-1234-5678", 0, 20, 1, 10)));

        assertThat(service.scan(USER, FILE)).isEqualTo(PiiScanService.Outcome.NONE);
        verifyNoInteractions(exposureAlerts);
    }

    @Test
    void notExtractedOrContentChanged_isSkipped() {
        when(documentRepository.findIndex(USER, FILE))
                .thenReturn(Optional.of(state(DocumentIndexStatus.UNSUPPORTED, false)));
        assertThat(service.scan(USER, FILE)).isEqualTo(PiiScanService.Outcome.NOT_EXTRACTED);

        when(documentRepository.findIndex(USER, FILE))
                .thenReturn(Optional.of(state(DocumentIndexStatus.INDEXED, false)));
        when(sourceReader.find(USER, FILE)).thenReturn(Optional.of(source("key-2"))); // 그 사이 새 내용
        assertThat(service.scan(USER, FILE)).isEqualTo(PiiScanService.Outcome.NOT_EXTRACTED);

        verify(scanRepository, never()).save(any());
    }

    private static DocumentIndexState state(DocumentIndexStatus status, boolean truncated) {
        return new DocumentIndexState(
                USER,
                FILE,
                2,
                KEY,
                status,
                100,
                2,
                truncated,
                null,
                null,
                1,
                DocumentIndexState.TEXT_FORMAT,
                List.of());
    }

    private static DocumentSource source(String key) {
        return new DocumentSource(
                USER,
                FILE,
                1,
                ResourceType.FILE,
                "a.txt",
                "txt",
                "text/plain",
                100,
                key,
                2,
                false,
                List.of(),
                Instant.now());
    }
}
