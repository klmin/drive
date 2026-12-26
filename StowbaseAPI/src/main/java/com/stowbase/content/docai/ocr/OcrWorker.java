package com.stowbase.content.docai.ocr;

import com.stowbase.content.docai.config.DocumentAiProperty;
import com.stowbase.content.docai.extract.DocumentExtractionService;
import com.stowbase.content.docai.extract.DocumentExtractionService.Outcome;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.SmartLifecycle;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 대기열에서 한 파일씩 꺼내 읽는다. 스레드마다 한 파일(동시 수 = stowbase.document.ocr.concurrency).
 * 워커가 죽으면 점유 시간이 지난 뒤 다른 워커가 이어받는다.
 */
@Slf4j
@RequiredArgsConstructor
public class OcrWorker implements SmartLifecycle {

    /** 읽기 상한에 더하는 여유(내려받기·저장) — 살아 있는 워커의 파일을 다른 워커가 집지 않게 */
    private static final Duration CLAIM_MARGIN = Duration.ofMinutes(5);

    private static final Duration MIN_RETRY_DELAY = Duration.ofMinutes(1);
    private static final Duration MAX_RETRY_DELAY = Duration.ofHours(1);

    /** 장애가 이만큼 이어지면 포기한다 — 이 파일에만 생기는 오류를 끝없이 되풀이하지 않게 */
    private static final Duration GIVE_UP_AFTER = Duration.ofHours(24);

    private static final Duration STOP_TIMEOUT = Duration.ofSeconds(10);

    private final OcrQueue queue;
    private final DocumentExtractionService extractionService;
    private final OcrTextExtractor engine;
    private final TransactionTemplate tx;
    private final DocumentAiProperty.Ocr property;

    private volatile List<Thread> threads = List.of();

    /** 엔진이 빠진 서버는 집지 않는다(다른 서버가 읽는다). OCR 을 끈 서버는 남은 대기를 '읽을 수 없음'으로 끝내려고 돈다 */
    @Override
    public void start() {
        if (engine.missing()) {
            return;
        }
        threads = IntStream.range(0, property.concurrency())
                .mapToObj(i -> Thread.ofPlatform().name("ocr-" + i).daemon(true).start(this::run))
                .toList();
    }

    @Override
    public void stop() {
        var stopping = threads;
        threads = List.of();
        stopping.forEach(Thread::interrupt);
        try {
            for (Thread thread : stopping) {
                thread.join(STOP_TIMEOUT);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public boolean isRunning() {
        return !threads.isEmpty();
    }

    private void run() {
        while (!Thread.currentThread().isInterrupted()) {
            boolean worked = false;
            try {
                worked = processNext();
            } catch (RuntimeException | Error e) { // 스레드가 끝나면 이 서버의 OCR 이 조용히 멈춘다
                log.warn("[Ocr] queue not available, will retry", e);
            }
            if (!worked) {
                try {
                    Thread.sleep(property.pollInterval());
                } catch (InterruptedException e) {
                    return;
                }
            }
        }
    }

    /** @return 한 파일을 끝냈는지 — 대기열이 비었거나 장애면 false(쉬었다 다시) */
    boolean processNext() {
        Instant now = Instant.now();
        OcrClaim claim =
                tx.execute(s -> queue.claim(now, now.plus(property.timeout()).plus(CLAIM_MARGIN))
                        .orElse(null));
        if (claim == null) {
            return false;
        }
        try {
            finish(claim, extractionService.recognize(claim));
            return true;
        } catch (RuntimeException e) {
            boolean stopping = Thread.interrupted(); // 표시가 남아 있으면 DB 연결을 얻지 못한다
            log.warn("[Ocr] failed: userSeq={}, resourceSeq={}", claim.userSeq(), claim.resourceSeq(), e);
            try {
                if (stopping) {
                    release(claim, Duration.ZERO);
                } else if (isTooOld(claim)) {
                    finish(claim, extractionService.giveUp(claim));
                } else {
                    release(claim, retryDelay(claim));
                }
            } finally {
                if (stopping) {
                    Thread.currentThread().interrupt();
                }
            }
            return false;
        }
    }

    private void finish(OcrClaim claim, Outcome outcome) {
        if (outcome == Outcome.SKIPPED) {
            tx.executeWithoutResult(s -> dropUnlessWanted(claim));
        }
    }

    /** 읽지 않기로 한 뒤 복원됐으면 남긴다 — 복원 이벤트는 대기 중인 파일을 다시 쌓지 않으므로 여기서 지우면 아무도 읽지 않는다 */
    private void dropUnlessWanted(OcrClaim claim) {
        queue.lock(claim);
        if (extractionService.isWanted(claim)) {
            queue.release(claim, Instant.now());
        } else if (!extractionService.isLive(claim) || !queue.stopWaiting(claim)) {
            queue.drop(claim);
        }
    }

    private void release(OcrClaim claim, Duration delay) {
        Instant retryAt = Instant.now().plus(delay);
        tx.executeWithoutResult(s -> queue.release(claim, retryAt));
    }

    /** 줄이 길어 하루 넘게 기다린 파일이 첫 실패에 끝나지 않게, 다시 읽어 본 것만 포기한다 */
    private static boolean isTooOld(OcrClaim claim) {
        return claim.retried() && claim.requestedAt().plus(GIVE_UP_AFTER).isBefore(Instant.now());
    }

    /** 기다린 만큼 더 쉰다 — 시도 수를 따로 세지 않고도 간격이 두 배씩 늘어난다 */
    private static Duration retryDelay(OcrClaim claim) {
        Duration waited = Duration.between(claim.requestedAt(), Instant.now());
        if (waited.compareTo(MIN_RETRY_DELAY) < 0) {
            return MIN_RETRY_DELAY;
        }
        return waited.compareTo(MAX_RETRY_DELAY) > 0 ? MAX_RETRY_DELAY : waited;
    }
}
