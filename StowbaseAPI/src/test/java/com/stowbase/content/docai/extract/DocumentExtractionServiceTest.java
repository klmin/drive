package com.stowbase.content.docai.extract;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.stowbase.common.file.model.FileData;
import com.stowbase.common.outbox.model.OutboxEvent;
import com.stowbase.common.outbox.service.OutboxAppender;
import com.stowbase.content.docai.config.DocumentAiProperty;
import com.stowbase.content.docai.extract.DocumentExtractionService.Outcome;
import com.stowbase.content.docai.metrics.DocumentAiMetrics;
import com.stowbase.content.docai.model.DocumentIndexState;
import com.stowbase.content.docai.model.DocumentIndexStatus;
import com.stowbase.content.docai.ocr.OcrClaim;
import com.stowbase.content.docai.ocr.OcrTextExtractor;
import com.stowbase.content.docai.repository.DocumentRepository;
import com.stowbase.content.docai.source.DocumentSource;
import com.stowbase.content.docai.source.DocumentSourceReader;
import com.stowbase.content.docai.tenant.DocumentAiTenantPolicy;
import com.stowbase.content.malware.exception.MalwareBlockedException;
import com.stowbase.content.pii.detect.PiiDetector;
import com.stowbase.content.pii.detect.TextSegment;
import com.stowbase.content.render.RenderProcessException;
import com.stowbase.drive.resource.enums.ResourceType;
import com.stowbase.drive.resource.insight.PiiLevel;
import com.stowbase.drive.storage.exception.StorageErrorCode;
import com.stowbase.drive.storage.exception.StorageException;
import com.stowbase.drive.storage.service.StorageService;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.io.ByteArrayInputStream;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.unit.DataSize;

class DocumentExtractionServiceTest {

    /** 글꼴이 깨져 쪽 번호만 읽힌 PDF */
    private static final ExtractedText BROKEN = new ExtractedText("- 1 -", List.of(0), false, true, List.of());

    /** 5쪽만 스캔한 PDF */
    private static final ExtractedText PARTLY_SCANNED =
            new ExtractedText("계약 본문", List.of(0), false, false, List.of(5));

    private final DocumentSourceReader sourceReader = mock(DocumentSourceReader.class);
    private final DocumentRepository documentRepository = mock(DocumentRepository.class);
    private final DocumentAiTenantPolicy tenantPolicy = mock(DocumentAiTenantPolicy.class);
    private final StorageService storage = mock(StorageService.class);
    private final TextExtractor textExtractor = mock(TextExtractor.class);
    private final OcrTextExtractor ocr = mock(OcrTextExtractor.class);
    private final OutboxAppender outbox = mock(OutboxAppender.class);
    private final TransactionTemplate tx = mock(TransactionTemplate.class);
    private final DocumentExtractionService service = new DocumentExtractionService(
            sourceReader,
            documentRepository,
            tenantPolicy,
            storage,
            textExtractor,
            ocr,
            new Chunker(800, 100),
            outbox,
            tx,
            new DocumentAiProperty.Extract(DataSize.ofMegabytes(1), 1000, Duration.ofSeconds(1), Set.of("pdf")),
            new DocumentAiMetrics(new SimpleMeterRegistry()));

    private static final Instant AT = Instant.parse("2026-01-01T00:00:00Z");

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        when(tenantPolicy.needsText(1)).thenReturn(true);
        when(tx.execute(any()))
                .thenAnswer(inv -> ((TransactionCallback<Object>) inv.getArgument(0)).doInTransaction(null));
        when(storage.getFileData("key")).thenAnswer(inv -> content());
    }

    @Test
    void 악성코드_안전망에_막힌_파일은_파서에_넣지_않고_FAILED_MALWARE_로_남긴다() {
        file("pdf", null);
        when(storage.getFileData("key")).thenThrow(MalwareBlockedException.detected(List.of("key")));

        assertThat(service.extract(1, 2, AT)).isEqualTo(Outcome.UNAVAILABLE);
        verifyUnavailable(DocumentIndexStatus.FAILED, DocumentExtractionService.MALWARE);
        verifyNoInteractions(textExtractor);
    }

    @Test
    void 이미지는_내려받지_않고_OCR_대기열에_넣는다() {
        file("png", null);
        when(ocr.supports("png")).thenReturn(true);

        assertThat(service.extract(1, 2, AT)).isEqualTo(Outcome.OCR_REQUESTED);
        verify(documentRepository).requestOcr(any(), eq(List.of()));
        verify(storage, never()).getFileData(any());
        verifyNoInteractions(outbox);
    }

    @Test
    void 글자가_없는_PDF_는_대기열에_넣고_엔진이_없으면_실패로_남긴다() throws Exception {
        file("pdf", null);
        when(textExtractor.extract(any(), eq("pdf"))).thenReturn(ExtractedText.plain(" ", false));

        assertThat(service.extract(1, 2, AT)).isEqualTo(Outcome.UNAVAILABLE);
        verifyUnavailable(DocumentIndexStatus.FAILED, DocumentIndexState.EMPTY_TEXT);

        when(ocr.supports("pdf")).thenReturn(true);
        assertThat(service.extract(1, 2, AT)).isEqualTo(Outcome.OCR_REQUESTED);
    }

    @Test
    void 글자가_없는_PDF_도_고른_쪽을_대기열에_남긴다() throws Exception {
        file("pdf", null);
        when(ocr.supports("pdf")).thenReturn(true);
        when(textExtractor.extract(any(), eq("pdf")))
                .thenReturn(new ExtractedText("\n", List.of(0, 0, 0), false, true, List.of(3)));
        when(ocr.choosePages(3, List.of(3))).thenReturn(List.of(1, 3));

        assertThat(service.extract(1, 2, AT)).isEqualTo(Outcome.OCR_REQUESTED);
        verify(documentRepository).requestOcr(any(), eq(List.of(1, 3)));
    }

    @Test
    void 저장해_둔_본문_없이_고른_쪽만_읽으면_일부만_읽었다고_남긴다() throws Exception {
        file(
                "pdf",
                new DocumentIndexState(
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
                        0,
                        DocumentIndexState.TEXT_FORMAT,
                        List.of(31)));
        when(ocr.supports("pdf")).thenReturn(true);
        var text = ExtractedText.plain("계약", false);
        when(ocr.extract(any(), eq("pdf"), eq(List.of(31)))).thenReturn(text);

        assertThat(service.recognize(claim(1))).isEqualTo(Outcome.EXTRACTED);
        verify(documentRepository).saveExtracted(any(), any(), eq(ExtractedText.plain("계약", true)), eq(1));
    }

    @Test
    void 다_읽지_못한_파일만_다시_OCR_한다() {
        when(ocr.supports("png")).thenReturn(true);

        file("png", state(DocumentIndexStatus.UNSUPPORTED, null));
        assertThat(service.extract(1, 2, AT)).isEqualTo(Outcome.OCR_REQUESTED);
        file("png", state(DocumentIndexStatus.FAILED, DocumentIndexState.OCR_CRASHED));
        assertThat(service.extract(1, 2, AT)).isEqualTo(Outcome.OCR_REQUESTED);
        file("png", state(DocumentIndexStatus.FAILED, DocumentIndexState.OCR_GAVE_UP));
        assertThat(service.extract(1, 2, AT)).isEqualTo(Outcome.OCR_REQUESTED);

        file("png", state(DocumentIndexStatus.FAILED, DocumentIndexState.OCR_EMPTY));
        assertThat(service.extract(1, 2, AT)).isEqualTo(Outcome.SKIPPED);
        file("png", state(DocumentIndexStatus.PENDING, null));
        assertThat(service.extract(1, 2, AT)).isEqualTo(Outcome.SKIPPED);
        file("png", state(DocumentIndexStatus.INDEXED, null));
        assertThat(service.extract(1, 2, AT)).isEqualTo(Outcome.REQUEUED);
    }

    @Test
    void 늦게_끝난_중복_추출은_그_사이_저장된_OCR_결과를_덮지_않는다() throws Exception {
        file("pdf", null);
        when(ocr.supports("pdf")).thenReturn(true);
        when(textExtractor.extract(any(), eq("pdf"))).thenAnswer(inv -> {
            when(documentRepository.lockIndex(1, 2))
                    .thenReturn(Optional.of(state(DocumentIndexStatus.EXTRACTED, null)));
            return ExtractedText.plain("", false);
        });

        assertThat(service.extract(1, 2, AT)).isEqualTo(Outcome.SKIPPED);
        verifyNothingSaved();
    }

    @Test
    void 본문이_있는_파일은_사유가_남아_있어도_대기열에_넣느라_지우지_않는다() {
        when(ocr.supports("png")).thenReturn(true);
        for (var status : DocumentIndexStatus.HAS_CHUNKS) {
            file("png", state(status, DocumentIndexState.OCR_CRASHED));
            assertThat(service.extract(1, 2, AT)).isEqualTo(Outcome.REQUEUED);

            file("png", null); // 처음 봤을 때는 없었는데 반영하려는 사이 다른 워커가 끝냈다
            when(documentRepository.lockIndex(1, 2)).thenReturn(Optional.of(state(status, null)));
            assertThat(service.extract(1, 2, AT)).isEqualTo(Outcome.SKIPPED);
        }
        verifyNothingSaved();
    }

    @Test
    void 스토리지에_원본이_없으면_끝내고_다른_장애는_다시_읽게_던진다() {
        pendingImage();
        when(storage.getFileData("key")).thenThrow(StorageException.type(StorageErrorCode.DOWNLOAD_FAILED));
        assertThatThrownBy(() -> service.recognize(claim(1))).isInstanceOf(StorageException.class);
        verifyNothingSaved();

        doThrow(StorageException.type(StorageErrorCode.NO_SUCH_KEY))
                .when(storage)
                .getFileData("key");
        assertThat(service.recognize(claim(1))).isEqualTo(Outcome.UNAVAILABLE);
        verifyUnavailable(DocumentIndexStatus.FAILED, DocumentIndexState.OBJECT_MISSING);
    }

    @Test
    void 포기한_파일은_백필로_다시_읽을_수_있는_사유로_남긴다() {
        pendingImage();
        assertThat(service.giveUp(claim(1))).isEqualTo(Outcome.UNAVAILABLE);
        verifyUnavailable(DocumentIndexStatus.FAILED, DocumentIndexState.OCR_GAVE_UP);
        assertThat(state(DocumentIndexStatus.FAILED, DocumentIndexState.OCR_GAVE_UP)
                        .worthOcr())
                .isTrue();
    }

    @Test
    void OCR_로_읽은_본문은_일반_문서와_같이_색인을_요청한다() throws Exception {
        pendingImage();
        var text = ExtractedText.plain("글자", false);
        when(ocr.extract(any(), eq("png"), any())).thenReturn(text);

        assertThat(service.recognize(claim(1))).isEqualTo(Outcome.EXTRACTED);
        verify(documentRepository).saveExtracted(any(), any(), eq(text), eq(1));
        verify(outbox).append(OutboxEvent.extracted(1, 2, AT, false));
    }

    @Test
    void 읽는_동안_새_버전이_올라오거나_휴지통에_가면_버린다() throws Exception {
        pendingImage();
        when(ocr.extract(any(), eq("png"), any())).thenAnswer(inv -> {
            when(sourceReader.find(1, 2)).thenReturn(Optional.of(source("png", "new-key", false)));
            return ExtractedText.plain("옛 내용", false);
        });
        assertThat(service.recognize(claim(1))).isEqualTo(Outcome.SKIPPED);

        pendingImage();
        when(ocr.extract(any(), eq("png"), any())).thenAnswer(inv -> {
            when(sourceReader.find(1, 2)).thenReturn(Optional.of(source("png", "key", true)));
            return ExtractedText.plain("지운 내용", false);
        });
        assertThat(service.recognize(claim(1))).isEqualTo(Outcome.SKIPPED);
        verifyNothingSaved();
    }

    @Test
    void 차례가_왔을_때_읽을_필요가_없어졌으면_내려받지_않는다() {
        when(ocr.supports("png")).thenReturn(true);
        when(sourceReader.find(1, 2)).thenReturn(Optional.of(source("png", "new-key", false)));
        assertThat(service.recognize(claim(1))).isEqualTo(Outcome.SKIPPED);

        pendingImage();
        when(tenantPolicy.needsText(1)).thenReturn(false);
        assertThat(service.recognize(claim(1))).isEqualTo(Outcome.SKIPPED);
        verifyNoInteractions(storage);
    }

    @Test
    void 다른_워커가_먼저_끝낸_파일은_덮지_않는다() throws Exception {
        file("png", state(DocumentIndexStatus.INDEXED, null));
        when(ocr.supports("png")).thenReturn(true);
        when(ocr.extract(any(), eq("png"), any())).thenReturn(ExtractedText.plain("글자", false));

        assertThat(service.recognize(claim(1))).isEqualTo(Outcome.SKIPPED);
        verifyNothingSaved();
    }

    @Test
    void OCR_에도_글자가_없거나_프로세스가_죽으면_대기로_남기지_않는다() throws Exception {
        pendingImage();
        when(ocr.extract(any(), eq("png"), any())).thenReturn(ExtractedText.plain("", false));
        assertThat(service.recognize(claim(1))).isEqualTo(Outcome.UNAVAILABLE);
        verifyUnavailable(DocumentIndexStatus.FAILED, DocumentIndexState.OCR_EMPTY);

        when(ocr.extract(any(), eq("png"), any())).thenThrow(new RenderProcessException(137));
        assertThat(service.recognize(claim(1))).isEqualTo(Outcome.UNAVAILABLE);
        verifyUnavailable(DocumentIndexStatus.FAILED, DocumentIndexState.OCR_CRASHED);
    }

    @Test
    void 읽다_WAS_가_죽기를_되풀이한_파일은_다시_읽지_않고_포기한다() {
        pendingImage();

        int attempt = DocumentExtractionService.MAX_OCR_ATTEMPTS + 1;
        assertThat(service.recognize(claim(attempt))).isEqualTo(Outcome.UNAVAILABLE);
        verifySaved(DocumentIndexStatus.FAILED, DocumentIndexState.OCR_CRASHED, attempt);
        verifyNoInteractions(storage);
    }

    @Test
    void 기다리는_동안_OCR_을_끄면_OCR_이_없던_때와_같은_상태로_끝낸다() {
        file("png", state(DocumentIndexStatus.PENDING, null));
        assertThat(service.recognize(claim(1))).isEqualTo(Outcome.UNAVAILABLE);
        verifyUnavailable(DocumentIndexStatus.UNSUPPORTED, null);

        file("pdf", state(DocumentIndexStatus.PENDING, null));
        assertThat(service.recognize(claim(1))).isEqualTo(Outcome.UNAVAILABLE);
        verifyUnavailable(DocumentIndexStatus.FAILED, DocumentIndexState.EMPTY_TEXT);
    }

    @Test
    void 옛_방식으로_추출한_PDF_는_다시_추출하고_색인도_다시_요청한다() throws Exception {
        file("pdf", oldText(DocumentIndexStatus.INDEXED));
        var text = ExtractedText.plain("548 Item", false);
        when(textExtractor.extract(any(), eq("pdf"))).thenReturn(text);

        assertThat(service.extract(1, 2, AT)).isEqualTo(Outcome.EXTRACTED);
        verify(documentRepository).saveExtracted(any(), any(), eq(text), anyInt());
        verify(outbox).append(OutboxEvent.extracted(1, 2, AT, true));
    }

    @Test
    void 추출_방식이_바뀌지_않은_형식과_지금_판의_본문은_다시_추출하지_않는다() {
        file("docx", oldText(DocumentIndexStatus.INDEXED));
        assertThat(service.extract(1, 2, AT)).isEqualTo(Outcome.REQUEUED);
        file("pdf", state(DocumentIndexStatus.INDEXED, null));
        assertThat(service.extract(1, 2, AT)).isEqualTo(Outcome.REQUEUED);

        verifyNoInteractions(textExtractor);
    }

    @Test
    void 글꼴이_깨진_PDF_는_읽은_만큼_저장해_검사하게_하고_대기열에_넣는다() throws Exception {
        when(textExtractor.extract(any(), eq("pdf"))).thenReturn(BROKEN);

        file("pdf", null);
        assertThat(service.extract(1, 2, AT)).isEqualTo(Outcome.EXTRACTED); // 엔진이 없다
        verify(documentRepository).saveExtracted(any(), any(), eq(BROKEN), anyInt());

        when(ocr.supports("pdf")).thenReturn(true);
        assertThat(service.extract(1, 2, AT)).isEqualTo(Outcome.OCR_REQUESTED);
        file("pdf", text(DocumentIndexStatus.INDEXED, 2));
        assertThat(service.extract(1, 2, AT)).isEqualTo(Outcome.OCR_REQUESTED);
        verify(documentRepository, times(2)).savePartial(any(), any(), eq(BROKEN));
        verify(outbox, times(2)).append(OutboxEvent.extracted(1, 2, AT, false));
        verify(outbox).append(OutboxEvent.extracted(1, 2, AT, true));
    }

    @Test
    void 엔진이_없으면_깨진_본문으로_있던_본문을_덮지_않는다() throws Exception {
        when(textExtractor.extract(any(), eq("pdf"))).thenReturn(BROKEN);
        file("pdf", oldText(DocumentIndexStatus.INDEXED));

        assertThat(service.extract(1, 2, AT)).isEqualTo(Outcome.REQUEUED);
        verify(documentRepository).keepText(1, 2);
        verifyNothingSaved();
    }

    @Test
    void 다시_추출하지_못하면_있던_본문을_지우지_않는다() throws Exception {
        when(ocr.supports("pdf")).thenReturn(true);
        file("pdf", oldText(DocumentIndexStatus.INDEXED));
        when(textExtractor.extract(any(), eq("pdf")))
                .thenReturn(ExtractedText.plain("", false)) // OCR 로 읽었던 스캔본
                .thenThrow(new ExtractionException(ExtractionException.Reason.PARSE_ERROR, "broken", null));
        assertThat(service.extract(1, 2, AT)).isEqualTo(Outcome.REQUEUED);
        assertThat(service.extract(1, 2, AT)).isEqualTo(Outcome.REQUEUED);

        verify(documentRepository, times(2)).keepText(1, 2);
        verifyNothingSaved();
    }

    @Test
    void 다음에는_될_수도_있는_실패면_본문을_두고_다음_백필이_다시_추출하게_한다() throws Exception {
        file("pdf", oldText(DocumentIndexStatus.INDEXED));
        when(textExtractor.extract(any(), eq("pdf")))
                .thenThrow(new ExtractionException(ExtractionException.Reason.TIMEOUT, "slow", null));
        assertThat(service.extract(1, 2, AT)).isEqualTo(Outcome.REQUEUED);

        doThrow(StorageException.type(StorageErrorCode.NO_SUCH_KEY))
                .doThrow(MalwareBlockedException.detected(List.of("key")))
                .doThrow(StorageException.type(StorageErrorCode.DOWNLOAD_FAILED))
                .when(storage)
                .getFileData("key");
        assertThat(service.extract(1, 2, AT)).isEqualTo(Outcome.REQUEUED);
        assertThat(service.extract(1, 2, AT)).isEqualTo(Outcome.REQUEUED);
        assertThatThrownBy(() -> service.extract(1, 2, AT)).isInstanceOf(StorageException.class);

        verify(documentRepository, never()).keepText(anyInt(), anyLong());
        verifyNothingSaved();
    }

    @Test
    void 다시_추출하는_사이_다른_워커가_끝냈으면_버린다() throws Exception {
        file("pdf", oldText(DocumentIndexStatus.INDEXED));
        when(textExtractor.extract(any(), eq("pdf"))).thenAnswer(inv -> {
            when(documentRepository.lockIndex(1, 2))
                    .thenReturn(Optional.of(state(DocumentIndexStatus.EXTRACTED, null)));
            return ExtractedText.plain("본문", false);
        });

        assertThat(service.extract(1, 2, AT)).isEqualTo(Outcome.SKIPPED);
        verifyNothingSaved();
    }

    @Test
    void OCR_본문_뒤에_저장해_둔_본문을_잇는다() throws Exception {
        pendingPartial();
        when(ocr.extract(any(), eq("pdf"), any())).thenReturn(new ExtractedText("관리번호", List.of(0), true));

        assertThat(service.recognize(claim(1))).isEqualTo(Outcome.EXTRACTED);

        ArgumentCaptor<List<DocumentChunk>> saved = ArgumentCaptor.captor();
        verify(documentRepository).saveExtracted(any(), saved.capture(), any(), eq(1));
        assertThat(saved.getValue())
                .extracting(DocumentChunk::chunkNo, DocumentChunk::content, DocumentChunk::charStart)
                .containsExactly(tuple(0, "관리번호", 0), tuple(1, "900101-1234568", 5));
        verify(outbox).append(OutboxEvent.extracted(1, 2, AT, true));
        // 이음매의 이름표를 번호의 문맥으로 읽지 않는다
        var segments = saved.getValue().stream()
                .map(c -> new TextSegment(c.charStart(), c.content(), c.pageNo()))
                .toList();
        assertThat(PiiDetector.standard().detect(segments).level(1)).isEqualTo(PiiLevel.HIGH);
    }

    @Test
    void 기다리는_동안_백필하면_대기열은_두고_저장해_둔_본문만_다시_검사하게_한다() {
        pendingPartial();

        assertThat(service.extract(1, 2, AT)).isEqualTo(Outcome.REQUEUED);
        verify(outbox).append(OutboxEvent.extracted(1, 2, AT, false));
        verifyNothingSaved();
    }

    @Test
    void OCR_로_읽지_못하면_이유와_상관없이_저장해_둔_본문으로_끝낸다() throws Exception {
        pendingPartial();
        when(ocr.extract(any(), eq("pdf"), any()))
                .thenReturn(ExtractedText.plain("", false))
                .thenThrow(new ExtractionException(ExtractionException.Reason.TIMEOUT, "slow", null))
                .thenThrow(new RenderProcessException(137));
        for (int i = 0; i < 3; i++) {
            assertThat(service.recognize(claim(1))).isEqualTo(Outcome.REQUEUED);
        }
        assertThat(service.recognize(claim(DocumentExtractionService.MAX_OCR_ATTEMPTS + 1)))
                .isEqualTo(Outcome.REQUEUED);
        assertThat(service.giveUp(claim(1))).isEqualTo(Outcome.REQUEUED);
        when(ocr.supports("pdf")).thenReturn(false); // 기다리는 동안 껐다
        assertThat(service.recognize(claim(1))).isEqualTo(Outcome.REQUEUED);

        verify(documentRepository, times(6)).settlePartial(1, 2, true);
        verifyNothingSaved();
    }

    @Test
    void 일부_쪽만_스캔한_PDF_는_엔진이_있을_때만_대기열에_넣는다() throws Exception {
        when(textExtractor.extract(any(), eq("pdf"))).thenReturn(PARTLY_SCANNED);
        file("pdf", oldText(DocumentIndexStatus.INDEXED));
        assertThat(service.extract(1, 2, AT)).isEqualTo(Outcome.EXTRACTED); // 읽은 글만으로도 본문이다

        when(ocr.supports("pdf")).thenReturn(true);
        assertThat(service.extract(1, 2, AT)).isEqualTo(Outcome.OCR_REQUESTED);
        verify(documentRepository).savePartial(any(), any(), eq(PARTLY_SCANNED));
    }

    @Test
    void 정해_둔_쪽만_읽어_앞쪽_본문_뒤에_잇고_그동안_만든_요약을_지운다() throws Exception {
        waitingForPages();
        when(ocr.extract(any(), eq("pdf"), eq(List.of(5))))
                .thenReturn(new ExtractedText("부속 합의", List.of(0, 0, 0, 0, 0), false));

        assertThat(service.recognize(claim(1))).isEqualTo(Outcome.EXTRACTED);

        ArgumentCaptor<List<DocumentChunk>> saved = ArgumentCaptor.captor();
        verify(documentRepository).saveExtracted(any(), saved.capture(), any(), eq(1));
        assertThat(saved.getValue())
                .extracting(DocumentChunk::chunkNo, DocumentChunk::content, DocumentChunk::pageNo)
                .containsExactly(tuple(0, "계약 본문", 1), tuple(1, "부속 합의", 5));
        verify(documentRepository).discardDerived(any());
        verify(outbox).append(OutboxEvent.extracted(1, 2, AT, true));
    }

    @Test
    void 정해_둔_쪽이_사진뿐이면_저장해_둔_본문이_전부고_읽지_못했으면_일부다() throws Exception {
        waitingForPages();
        when(ocr.extract(any(), eq("pdf"), any()))
                .thenReturn(ExtractedText.plain("", false))
                .thenThrow(new RenderProcessException(137));

        assertThat(service.recognize(claim(1))).isEqualTo(Outcome.REQUEUED);
        verify(documentRepository).settlePartial(1, 2, false);
        assertThat(service.recognize(claim(1))).isEqualTo(Outcome.REQUEUED);
        verify(documentRepository).settlePartial(1, 2, true);
        verifyNothingSaved();
    }

    @Test
    void 상한_때문에_보지_못한_쪽이_있으면_글자가_없어도_일부다() throws Exception {
        waitingForPages();
        when(ocr.extract(any(), eq("pdf"), any())).thenReturn(ExtractedText.plain("", true));

        assertThat(service.recognize(claim(1))).isEqualTo(Outcome.REQUEUED);
        verify(documentRepository).settlePartial(1, 2, true);
    }

    @Test
    void 쪽을_기다리는_동안_백필하면_다시_추출하지_않는다() {
        waitingForPages();

        assertThat(service.extract(1, 2, AT)).isEqualTo(Outcome.REQUEUED);
        verifyNoInteractions(textExtractor);
    }

    @Test
    void 글자를_하나도_못_바꾼_PDF_는_OCR_로_읽어_둔_본문을_지우지_않는다() throws Exception {
        file("pdf", oldText(DocumentIndexStatus.INDEXED));
        when(ocr.supports("pdf")).thenReturn(true);
        when(textExtractor.extract(any(), eq("pdf")))
                .thenReturn(new ExtractedText("\n", List.of(0), false, true, List.of()));

        assertThat(service.extract(1, 2, AT)).isEqualTo(Outcome.REQUEUED);
        verifyNothingSaved();
    }

    @Test
    void 이미_OCR_로_읽은_깨진_PDF_는_백필해도_읽어_둔_본문을_버리지_않는다() throws Exception {
        when(ocr.supports("pdf")).thenReturn(true);
        when(textExtractor.extract(any(), eq("pdf"))).thenReturn(BROKEN);
        file("pdf", text(DocumentIndexStatus.INDEXED, 3));

        assertThat(service.extract(1, 2, AT)).isEqualTo(Outcome.REQUEUED);
        verify(documentRepository).keepText(1, 2);
        verify(documentRepository, never()).savePartial(any(), any(), any());
        verifyNothingSaved();
    }

    private static DocumentIndexState oldText(DocumentIndexStatus status) {
        return text(status, DocumentIndexState.TEXT_FORMAT - 1);
    }

    private static DocumentIndexState text(DocumentIndexStatus status, int textFormat) {
        return new DocumentIndexState(1, 2, 1, "key", status, 10, 1, false, "model#2", null, 1, textFormat, List.of());
    }

    private void pendingPartial() {
        file(
                "pdf",
                new DocumentIndexState(
                        1,
                        2,
                        1,
                        "key",
                        DocumentIndexStatus.PENDING,
                        14,
                        1,
                        true,
                        null,
                        null,
                        0,
                        DocumentIndexState.TEXT_FORMAT - 1,
                        List.of()));
        when(ocr.supports("pdf")).thenReturn(true);
        when(documentRepository.findRawChunks(1, 2, 1))
                .thenReturn(List.of(new DocumentChunk(0, "900101-1234568", 0, 14, 1, 14)));
    }

    /** 1쪽은 읽어 색인했고 5쪽을 기다린다 */
    private void waitingForPages() {
        file(
                "pdf",
                new DocumentIndexState(
                        1,
                        2,
                        1,
                        "key",
                        DocumentIndexStatus.INDEXED,
                        5,
                        1,
                        true,
                        "model#2",
                        null,
                        0,
                        DocumentIndexState.TEXT_FORMAT - 1,
                        List.of(5)));
        when(ocr.supports("pdf")).thenReturn(true);
        when(documentRepository.findRawChunks(1, 2, 1)).thenReturn(List.of(new DocumentChunk(0, "계약 본문", 0, 5, 1, 3)));
    }

    private void pendingImage() {
        file("png", state(DocumentIndexStatus.PENDING, null));
        when(ocr.supports("png")).thenReturn(true);
    }

    private static OcrClaim claim(int attempt) {
        return new OcrClaim(1, 2, "key", attempt, AT, false);
    }

    private void verifyUnavailable(DocumentIndexStatus status, String reason) {
        verifySaved(status, reason, 1);
    }

    private void verifySaved(DocumentIndexStatus status, String reason, int attempt) {
        verify(documentRepository).saveUnavailable(any(), eq(status), eq(reason), eq(attempt));
    }

    private void verifyNothingSaved() {
        verify(documentRepository, never()).saveExtracted(any(), any(), any(), anyInt());
        verify(documentRepository, never()).saveUnavailable(any(), any(), any(), anyInt());
        verify(documentRepository, never()).requestOcr(any(), any());
    }

    private void file(String ext, DocumentIndexState state) {
        when(sourceReader.find(1, 2)).thenReturn(Optional.of(source(ext, "key", false)));
        when(documentRepository.findIndex(1, 2)).thenReturn(Optional.ofNullable(state));
        when(documentRepository.lockIndex(1, 2)).thenReturn(Optional.ofNullable(state));
    }

    private static DocumentSource source(String ext, String key, boolean deleted) {
        return new DocumentSource(
                1,
                2,
                1,
                ResourceType.FILE,
                "a." + ext,
                ext,
                "application/octet-stream",
                10,
                key,
                1,
                deleted,
                List.of(),
                Instant.now());
    }

    private static DocumentIndexState state(DocumentIndexStatus status, String failReason) {
        return new DocumentIndexState(
                1, 2, 1, "key", status, 0, 0, false, null, failReason, 1, DocumentIndexState.TEXT_FORMAT, List.of());
    }

    private static FileData content() {
        return new FileData("application/octet-stream", new ByteArrayInputStream(new byte[] {1}), 1);
    }
}
