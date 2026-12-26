package com.stowbase.content.docai.ocr;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.assertArg;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.stowbase.content.docai.extract.DocumentExtractionService;
import com.stowbase.content.docai.extract.DocumentExtractionService.Outcome;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.function.Consumer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

class OcrWorkerTest {

    private final OcrQueue queue = mock(OcrQueue.class);
    private final DocumentExtractionService extraction = mock(DocumentExtractionService.class);
    private final OcrTextExtractor engine = mock(OcrTextExtractor.class);
    private final TransactionTemplate tx = mock(TransactionTemplate.class);
    private final OcrWorker worker =
            new OcrWorker(queue, extraction, engine, tx, OcrFixtures.property(1, Duration.ofMinutes(5)));

    @BeforeEach
    void setUp() {
        when(tx.execute(any()))
                .thenAnswer(i -> i.<TransactionCallback<Object>>getArgument(0).doInTransaction(null));
        doAnswer(i -> {
                    i.<Consumer<TransactionStatus>>getArgument(0).accept(null);
                    return null;
                })
                .when(tx)
                .executeWithoutResult(any());
        when(queue.claim(any(), any())).thenReturn(Optional.empty());
    }

    @Test
    void 읽을_필요가_없어진_파일은_대기열에서_뺀다() {
        OcrClaim claim = claimed(Duration.ZERO);
        when(extraction.recognize(claim)).thenReturn(Outcome.SKIPPED);

        assertThat(worker.processNext()).isTrue();
        verify(queue).drop(claim);
    }

    @Test
    void 읽지_않기로_한_사이_복원된_파일은_대기열에_남긴다() {
        OcrClaim claim = claimed(Duration.ZERO);
        when(extraction.recognize(claim)).thenReturn(Outcome.SKIPPED);
        when(extraction.isWanted(claim)).thenReturn(true);

        assertThat(worker.processNext()).isTrue();

        var inOrder = inOrder(queue, extraction);
        inOrder.verify(queue).lock(claim);
        inOrder.verify(extraction).isWanted(claim);
        inOrder.verify(queue).release(eq(claim), any());
        verify(queue, never()).drop(any());
    }

    @Test
    void AI_를_꺼서_읽지_않는_파일은_쓰던_본문이_있으면_대기만_푼다() {
        OcrClaim claim = claimed(Duration.ZERO);
        when(extraction.recognize(claim)).thenReturn(Outcome.SKIPPED);
        when(extraction.isLive(claim)).thenReturn(true);
        when(queue.stopWaiting(claim)).thenReturn(true);

        assertThat(worker.processNext()).isTrue();
        verify(queue).stopWaiting(claim);
        verify(queue, never()).drop(any());
    }

    @Test
    void 휴지통에_간_파일은_쓰던_본문이_있어도_뺀다() {
        OcrClaim claim = claimed(Duration.ZERO);
        when(extraction.recognize(claim)).thenReturn(Outcome.SKIPPED);
        when(queue.stopWaiting(claim)).thenReturn(true);

        assertThat(worker.processNext()).isTrue();
        verify(queue, never()).stopWaiting(any());
        verify(queue).drop(claim);
    }

    @Test
    void 끝낸_파일은_대기열을_건드리지_않는다() {
        OcrClaim claim = claimed(Duration.ZERO);
        when(extraction.recognize(claim)).thenReturn(Outcome.EXTRACTED);

        assertThat(worker.processNext()).isTrue();
        verify(queue, never()).drop(any());
        verify(queue, never()).release(any(), any());
    }

    @Test
    void 장애로_실패하면_기다린_만큼_쉬었다가_다시_읽는다() {
        for (var expected : new Duration[][] {
            {Duration.ZERO, Duration.ofMinutes(1)},
            {Duration.ofMinutes(10), Duration.ofMinutes(10)},
            {Duration.ofHours(23), Duration.ofHours(1)},
            {Duration.ofDays(2), Duration.ofHours(1)} // 줄이 길었을 뿐 처음 읽어 본 파일이다
        }) {
            OcrClaim claim = claimed(expected[0]);
            when(extraction.recognize(claim)).thenThrow(new IllegalStateException("storage down"));

            assertThat(worker.processNext()).isFalse();
            verify(queue)
                    .release(
                            eq(claim),
                            assertArg(retryAt -> assertThat(Duration.between(Instant.now(), retryAt))
                                    .isCloseTo(expected[1], Duration.ofSeconds(10))));
        }
    }

    @Test
    void 하루_넘게_실패한_파일은_포기한다() {
        OcrClaim claim = claimed(Duration.ofHours(25), true);
        when(extraction.recognize(claim)).thenThrow(new IllegalStateException("storage down"));
        when(extraction.giveUp(claim)).thenReturn(Outcome.UNAVAILABLE);

        assertThat(worker.processNext()).isFalse();
        verify(extraction).giveUp(claim);
        verify(queue, never()).release(any(), any());
        verify(queue, never()).drop(any());
    }

    @Test
    void 서버를_끄면_읽던_파일을_바로_다시_읽을_수_있게_놓는다() {
        OcrClaim claim = claimed(Duration.ofMinutes(30));
        when(extraction.recognize(claim)).thenAnswer(i -> {
            try {
                Thread.sleep(Duration.ofMinutes(1));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            throw new IllegalStateException("ocr interrupted");
        });

        worker.start();
        verify(extraction, timeout(5_000)).recognize(claim);
        worker.stop();

        verify(queue)
                .release(eq(claim), assertArg(retryAt -> assertThat(retryAt).isBeforeOrEqualTo(Instant.now())));
        assertThat(worker.isRunning()).isFalse();
    }

    @Test
    void 엔진이_없는_서버는_집지_않는다() {
        when(engine.missing()).thenReturn(true);

        worker.start();

        assertThat(worker.isRunning()).isFalse();
        verifyNoInteractions(queue);
    }

    @Test
    void 대기열을_읽지_못해도_멈추지_않는다() {
        when(queue.claim(any(), any()))
                .thenThrow(new IllegalStateException("db down"))
                .thenReturn(Optional.empty());

        worker.start();
        await().atMost(Duration.ofSeconds(5))
                .untilAsserted(() -> verify(queue, atLeast(2)).claim(any(), any()));
        worker.stop();
    }

    private OcrClaim claimed(Duration waited) {
        return claimed(waited, false);
    }

    private OcrClaim claimed(Duration waited, boolean retried) {
        var claim = new OcrClaim(1, 2, "key", 1, Instant.now().minus(waited), retried);
        when(queue.claim(any(), any())).thenReturn(Optional.of(claim)).thenReturn(Optional.empty());
        return claim;
    }
}
