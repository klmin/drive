package com.stowbase.content.docai.extract;

import static com.stowbase.content.docai.model.DocumentIndexState.EMPTY_TEXT;
import static com.stowbase.content.docai.model.DocumentIndexState.OBJECT_MISSING;
import static com.stowbase.content.docai.model.DocumentIndexState.OCR_CRASHED;
import static com.stowbase.content.docai.model.DocumentIndexState.OCR_EMPTY;
import static com.stowbase.content.docai.model.DocumentIndexState.OCR_GAVE_UP;

import com.stowbase.common.outbox.model.OutboxEvent;
import com.stowbase.common.outbox.service.OutboxAppender;
import com.stowbase.content.docai.config.DocumentAiProperty;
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
import com.stowbase.content.render.RenderProcessException;
import com.stowbase.drive.storage.exception.StorageErrorCode;
import com.stowbase.drive.storage.exception.StorageException;
import com.stowbase.drive.storage.service.StorageService;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 추출기(content 토픽) — S3 → Tika → 청크 → PG, 상태 EXTRACTED, extracted 이벤트(outbox, 같은 트랜잭션).
 * <ul>
 *   <li>멱등: 이벤트가 아니라 PG 현재 상태로 판단한다. 지금 내용(storage key)을 이미 처리했으면(성공·실패 무관) 건너뛴다</li>
 *   <li>단, 청크가 있는(EXTRACTED·INDEXED) 문서는 다시 추출하지 않고 extracted 이벤트만 다시 쌓는다 —
 *       색인 단계가 DLQ 로 빠진 문서와 색인 형식이 바뀐 문서를 백필 재실행으로 다시 색인하는 경로다
 *       (색인할지는 색인기가 PG 상태로 판단하므로 중복에 멱등)</li>
 *   <li>옛 방식으로 추출한 본문({@link DocumentIndexState#outdatedText})은 예외로 다시 추출한다. 이번에 실패하면 있던 본문을 그대로 쓴다</li>
 *   <li>일부만 읽힌 PDF(글꼴이 깨짐, 글자가 그림·도형으로만 있는 쪽)는 읽은 만큼 저장해 두고 OCR 로 보낸다. 본문이라 할 것이
 *       없으면 PENDING 인 채로 민감정보만 검사하고, 있으면 기다리는 동안에도 일반 문서처럼 쓴다. OCR 이 끝나면 저장해 둔 본문과
 *       잇고, 어떤 이유로든 읽지 못하면 저장해 둔 본문으로 끝낸다</li>
 *   <li>파일 자체 문제(형식·크기·손상·암호·시간 초과·빈 본문)는 상태로 남기고 끝낸다 — 재시도해도 같다</li>
 *   <li>스토리지·DB 장애는 예외로 던진다 — 컨슈머 재시도(지수 백오프) → DLQ, OCR 은 대기열에 남아 하루 동안 다시</li>
 *   <li>다운로드·추출 동안 DB 트랜잭션을 잡지 않는다. 반영 트랜잭션에서 내용과 상태를 다시 보고, 내용이 바뀌었거나(새 이벤트가 처리) 다른 워커가 끝냈으면 버린다</li>
 * </ul>
 */
@Slf4j
@RequiredArgsConstructor
public class DocumentExtractionService {

    /** 악성코드 안전망에 막힌 파일의 실패 사유 */
    static final String MALWARE = "MALWARE";

    /** 다음에는 될 수도 있는 실패(원본 없음은 버킷 설정이 틀렸을 때도 난다) — 본문을 다시 추출하던 중이면 다음 백필이 또 해 본다 */
    private static final Set<String> RETRYABLE = Set.of(
            "malware",
            "object_missing",
            ExtractionException.Reason.TIMEOUT.name().toLowerCase(Locale.ROOT));

    /** 읽다 WAS 가 죽는 일을 이만큼 되풀이하면 포기한다 */
    static final int MAX_OCR_ATTEMPTS = 3;

    public enum Outcome {
        EXTRACTED,
        REQUEUED,
        /** 글자가 그림·도형으로만 있거나 글꼴이 깨져 OCR 대기열에 넣었다 */
        OCR_REQUESTED,
        UNAVAILABLE,
        SKIPPED
    }

    private final DocumentSourceReader sourceReader;
    private final DocumentRepository documentRepository;
    private final DocumentAiTenantPolicy tenantPolicy;
    private final StorageService storageService;
    private final TextExtractor textExtractor;
    private final OcrTextExtractor ocr;
    private final Chunker chunker;
    private final OutboxAppender outboxAppender;
    private final TransactionTemplate tx;
    private final DocumentAiProperty.Extract limits;
    private final DocumentAiMetrics metrics;

    /**
     * @param sourceAt 원 이벤트 발생 시각 — 검색 가능까지 지연 측정용으로 다음 단계에 넘긴다
     */
    public Outcome extract(int userSeq, long resourceSeq, Instant sourceAt) {
        DocumentSource source = findTarget(userSeq, resourceSeq);
        if (source == null) {
            return Outcome.SKIPPED;
        }
        String key = source.storageKey();
        var state = documentRepository
                .findIndex(userSeq, resourceSeq)
                .filter(s -> s.contentKey().equals(key));
        var job = new Job(
                source,
                extOf(source),
                sourceAt,
                state.map(DocumentIndexState::attempt).orElse(0) + 1,
                // 늦게 끝난 중복 추출이 그 사이 저장된 결과나 OCR 대기를 덮지 않게
                current -> current.filter(s -> s.contentKey().equals(key))
                        .map(DocumentIndexState::worthOcr)
                        .orElse(true),
                false,
                null,
                List.of());
        boolean readable = ocr.supports(job.ext());
        boolean retryOcr =
                readable && state.filter(DocumentIndexState::worthOcr).isPresent();
        if (state.isPresent() && !retryOcr) {
            if (!state.get().hasChunksOf(key)) {
                return Outcome.SKIPPED;
            }
            return state.get().outdatedText(job.ext()) && withinLimits(job)
                    ? refresh(job, state.get())
                    : requeue(source, sourceAt);
        }
        if (!limits.supports(job.ext()) && !readable) {
            return unavailable(job, DocumentIndexStatus.UNSUPPORTED, null, "unsupported");
        }
        if (source.sizeByte() > limits.maxFileSize().toBytes()) {
            return unavailable(job, DocumentIndexStatus.TOO_LARGE, null, "too_large");
        }
        if (!limits.supports(job.ext())) { // 이미지
            return requestOcr(job, List.of());
        }
        return read(
                job,
                textExtractor,
                text -> readable // 스캔본 PDF 등 — 글자가 그림으로만 있다
                        ? requestOcr(job, ocr.choosePages(text.pageStarts().size(), text.unreadablePages()))
                        : unavailable(job, DocumentIndexStatus.FAILED, EMPTY_TEXT, "empty"));
    }

    private boolean withinLimits(Job job) {
        return limits.supports(job.ext())
                && job.source().sizeByte() <= limits.maxFileSize().toBytes();
    }

    /** 옛 방식으로 추출한 본문을 바꾼다. OCR 로 읽은 PDF 처럼 이번에 글자를 얻지 못하면 있던 본문을 둔다 */
    private Outcome refresh(Job first, DocumentIndexState old) {
        String key = first.source().storageKey();
        var job = new Job(
                first.source(),
                first.ext(),
                first.sourceAt(),
                first.attempt(),
                current -> current.filter(s -> s.contentKey().equals(key))
                        .filter(s -> s.outdatedText(first.ext()))
                        .isPresent(),
                true,
                null,
                List.of());
        try {
            return read(
                    job,
                    (file, ext) -> {
                        var text = textExtractor.extract(file, ext);
                        // OCR 로 읽어 둔 본문을 지우고 다시 읽다 실패하면 찾아 둔 민감정보까지 사라진다
                        return old.recognizedBrokenFont() && text.brokenFont() ? ExtractedText.plain("", false) : text;
                    },
                    text -> unavailable(job, DocumentIndexStatus.FAILED, EMPTY_TEXT, "empty"));
        } catch (StorageException e) {
            if (e.getCode() != StorageErrorCode.NO_SUCH_KEY) {
                throw e;
            }
            return unavailable(job, DocumentIndexStatus.FAILED, OBJECT_MISSING, "object_missing");
        }
    }

    /**
     * 점유한 파일을 OCR 로 읽는다.
     *
     * @return SKIPPED 면 읽을 필요가 없어졌다(휴지통·새 내용·탐지 끔·다른 워커가 끝냄)
     */
    public Outcome recognize(OcrClaim claim) {
        Job job = findJob(claim);
        if (job == null) {
            return Outcome.SKIPPED;
        }
        if (!ocr.supports(job.ext())) { // 요청한 뒤 OCR 을 껐다
            return limits.supports(job.ext())
                    ? unavailable(job, DocumentIndexStatus.FAILED, EMPTY_TEXT, "empty")
                    : unavailable(job, DocumentIndexStatus.UNSUPPORTED, null, "unsupported");
        }
        if (claim.attempt() > MAX_OCR_ATTEMPTS) {
            return unavailable(job, DocumentIndexStatus.FAILED, OCR_CRASHED, "ocr_crashed");
        }
        try {
            var pages = job.ocrPages();
            return read(
                    job,
                    (file, ext) -> ocr.extract(file, ext, pages)
                            // 저장해 둔 본문도 없이 고른 쪽만 읽으면 나머지 쪽은 본 적이 없다
                            .truncatedIf(job.partial() == null && !pages.isEmpty()),
                    // 고른 쪽을 끝까지 봐도 글자가 없으면(사진) 저장해 둔 본문이 전부다
                    text -> job.partial() == null
                            ? unavailable(job, DocumentIndexStatus.FAILED, OCR_EMPTY, "ocr_empty")
                            : settle(job, pages.isEmpty() || text.truncated(), "ocr_empty"));
        } catch (RenderProcessException e) { // 다시 해도 죽는 파일이 줄을 막지 않게 끝낸다. 백필하면 다시 읽는다
            log.warn(
                    "[DocumentExtraction] ocr crashed userSeq={} resourceSeq={}",
                    claim.userSeq(),
                    claim.resourceSeq(),
                    e);
            return unavailable(job, DocumentIndexStatus.FAILED, OCR_CRASHED, "ocr_crashed");
        } catch (StorageException e) {
            if (e.getCode() != StorageErrorCode.NO_SUCH_KEY) {
                throw e;
            }
            return unavailable(job, DocumentIndexStatus.FAILED, OBJECT_MISSING, "object_missing");
        }
    }

    /** 장애가 이어져 읽기를 포기한다. 백필하면 다시 읽는다 */
    public Outcome giveUp(OcrClaim claim) {
        Job job = findJob(claim);
        return job == null ? Outcome.SKIPPED : unavailable(job, DocumentIndexStatus.FAILED, OCR_GAVE_UP, "ocr_gave_up");
    }

    /** 지금도 읽어야 하는 파일인지 */
    public boolean isWanted(OcrClaim claim) {
        return findJob(claim) != null;
    }

    /** 휴지통이 아니고 내용도 그대로인지 — 문서 AI·탐지를 껐는지는 보지 않는다 */
    public boolean isLive(OcrClaim claim) {
        return sourceReader
                .find(claim.userSeq(), claim.resourceSeq())
                .filter(source -> source.isLiveFile() && claim.contentKey().equals(source.storageKey()))
                .isPresent();
    }

    private Job findJob(OcrClaim claim) {
        DocumentSource source = findTarget(claim.userSeq(), claim.resourceSeq());
        if (source == null || !source.storageKey().equals(claim.contentKey())) {
            return null;
        }
        var waiting = documentRepository
                .findIndex(claim.userSeq(), claim.resourceSeq())
                .filter(s -> s.awaitingOcr(claim.contentKey()));
        var partial = waiting.filter(DocumentIndexState::hasText).orElse(null);
        return new Job(
                source,
                extOf(source),
                claim.requestedAt(),
                claim.attempt(),
                current ->
                        current.filter(s -> s.awaitingOcr(claim.contentKey())).isPresent(),
                partial != null,
                partial,
                waiting.map(DocumentIndexState::ocrPages).orElse(List.of()));
    }

    /**
     * 파일 하나의 처리.
     *
     * @param writable 결과를 반영해도 되는지 — 반영 직전의 상태로 판단한다
     * @param hasText  쓸 수 있는 본문이 이미 있다 — 본문을 얻지 못해도 지우지 않는다
     * @param partial OCR 을 기다리며 본문을 저장해 둔 상태(일부만 읽힌 PDF), 없으면 null
     * @param ocrPages OCR 로 읽을 쪽, 비어 있으면 모든 쪽
     */
    private record Job(
            DocumentSource source,
            String ext,
            Instant sourceAt,
            int attempt,
            Predicate<Optional<DocumentIndexState>> writable,
            boolean hasText,
            DocumentIndexState partial,
            List<Integer> ocrPages) {}

    /** @return 본문을 꺼낼 파일. 없어졌거나 휴지통·폴더면 null — 색인 정리는 메타 이벤트가 한다 */
    private DocumentSource findTarget(int userSeq, long resourceSeq) {
        return sourceReader
                .find(userSeq, resourceSeq)
                .filter(source -> source.isLiveFile() && source.storageKey() != null)
                .filter(source -> tenantPolicy.needsText(source.tenantSeq()))
                .orElse(null);
    }

    private static String extOf(DocumentSource source) {
        return source.ext() == null ? null : source.ext().toLowerCase(Locale.ROOT);
    }

    private Outcome requeue(DocumentSource source, Instant sourceAt) {
        boolean queued = commitIfCurrent(source, s -> {
            outboxAppender.append(OutboxEvent.extracted(s.userSeq(), s.resourceSeq(), sourceAt, false));
            return true;
        });
        return queued ? Outcome.REQUEUED : Outcome.SKIPPED;
    }

    /** 대기열에 넣는다 — PENDING 인 행이 곧 대기열이다(OcrQueue) */
    private Outcome requestOcr(Job job, List<Integer> pages) {
        boolean requested = commit(job, s -> documentRepository.requestOcr(s, pages));
        return requested ? Outcome.OCR_REQUESTED : Outcome.SKIPPED;
    }

    /** 일부만 읽힌 PDF — 읽은 글자는 버리지 않는다. 버리면 OCR 을 기다리는 동안 민감정보 검사와 공유 차단이 비고, OCR 이 놓친 번호도 사라진다 */
    private Outcome requestOcr(Job job, ExtractedText partial) {
        List<DocumentChunk> chunks = chunker.split(partial);
        boolean requested = commit(job, s -> {
            documentRepository.savePartial(s, chunks, partial);
            outboxAppender.append(OutboxEvent.extracted(s.userSeq(), s.resourceSeq(), job.sourceAt(), job.hasText()));
        });
        return requested ? Outcome.OCR_REQUESTED : Outcome.SKIPPED;
    }

    /** OCR 본문과 저장해 둔 본문을 잇는다 — 앞쪽에서 시작하는 것이 먼저, 같은 쪽이면 OCR 이 먼저다 */
    private List<DocumentChunk> withPartial(Job job, List<DocumentChunk> recognized) {
        if (job.partial() == null) {
            return recognized;
        }
        var stored = documentRepository.findRawChunks(
                job.source().userSeq(),
                job.source().resourceSeq(),
                job.partial().versionNumber());
        return firstPage(stored) < firstPage(recognized) ? join(stored, recognized) : join(recognized, stored);
    }

    private static int firstPage(List<DocumentChunk> chunks) {
        return chunks.isEmpty() || chunks.getFirst().pageNo() == null
                ? Integer.MAX_VALUE
                : chunks.getFirst().pageNo();
    }

    /** 청크를 나눠 두어 민감정보 탐지가 한쪽 끝의 낱말을 다른 쪽 번호의 문맥으로 읽지 않는다 */
    private static List<DocumentChunk> join(List<DocumentChunk> front, List<DocumentChunk> back) {
        int chars = front.isEmpty() ? 0 : front.getLast().charEnd() + 1;
        return Stream.concat(front.stream(), back.stream().map(c -> c.after(front.size(), chars)))
                .toList();
    }

    /** 본문을 꺼내 청크로 저장하고 색인을 요청한다 */
    private Outcome read(Job job, TextExtractor extractor, Function<ExtractedText, Outcome> onBlank) {
        DocumentSource source = job.source();
        Path file;
        try {
            file = download(source.storageKey());
        } catch (MalwareBlockedException e) { // 감염 파일은 파서(Tika)에 넣지 않는다 — 재시도 대상도 아니다
            return unavailable(job, DocumentIndexStatus.FAILED, MALWARE, "malware");
        }
        long started = System.nanoTime();
        try {
            ExtractedText text = extractor.extract(file, job.ext());
            if (text.isBlank()) {
                return onBlank.apply(text);
            }
            if (text.needsOcr() && ocr.supports(job.ext())) {
                return requestOcr(job, text);
            }
            // 엔진이 없어도 처음이면 읽은 만큼 쓴다. 있던 본문은 OCR 로 읽은 것일 수 있어 덮지 않는다
            if (text.unreadable() && job.hasText()) {
                return onBlank.apply(text);
            }
            List<DocumentChunk> chunks = chunker.split(text);
            metrics.extracted(job.ext(), text.truncated() ? "truncated" : "ok", elapsed(started));
            boolean saved = commit(job, s -> {
                documentRepository.saveExtracted(s, withPartial(job, chunks), text, job.attempt());
                if (job.partial() != null) {
                    documentRepository.discardDerived(s);
                }
                // 바꾸는 사이 옛 본문의 색인이 끝나 INDEXED 로 적었을 수 있다 — 그래도 다시 색인하게 한다
                outboxAppender.append(
                        OutboxEvent.extracted(s.userSeq(), s.resourceSeq(), job.sourceAt(), job.hasText()));
            });
            return saved ? Outcome.EXTRACTED : Outcome.SKIPPED;
        } catch (ExtractionException e) {
            log.info(
                    "[DocumentExtraction] failed userSeq={} resourceSeq={} ext={} reason={}",
                    source.userSeq(),
                    source.resourceSeq(),
                    job.ext(),
                    e.failReason());
            return unavailable(
                    job,
                    DocumentIndexStatus.FAILED,
                    e.failReason(),
                    e.getReason().name().toLowerCase(Locale.ROOT),
                    started);
        } finally {
            deleteQuietly(file);
        }
    }

    private Outcome unavailable(Job job, DocumentIndexStatus status, String reason, String outcome) {
        return unavailable(job, status, reason, outcome, System.nanoTime());
    }

    private Outcome unavailable(Job job, DocumentIndexStatus status, String reason, String outcome, long started) {
        if (job.partial() != null) {
            return settle(job, true, outcome);
        }
        metrics.extracted(job.ext(), outcome, elapsed(started));
        if (job.hasText()) {
            boolean kept = commit(job, s -> {
                if (!RETRYABLE.contains(outcome)) {
                    documentRepository.keepText(s.userSeq(), s.resourceSeq());
                }
                outboxAppender.append(OutboxEvent.extracted(s.userSeq(), s.resourceSeq(), job.sourceAt(), false));
            });
            return kept ? Outcome.REQUEUED : Outcome.SKIPPED;
        }
        boolean saved = commit(job, s -> documentRepository.saveUnavailable(s, status, reason, job.attempt()));
        return saved ? Outcome.UNAVAILABLE : Outcome.SKIPPED;
    }

    /**
     * 저장해 둔 본문으로 끝낸다
     *
     * @param truncated 읽지 못한 글자가 남아 있을 수 있는지
     */
    private Outcome settle(Job job, boolean truncated, String outcome) {
        metrics.extracted(job.ext(), outcome, Duration.ZERO);
        boolean settled = commit(job, s -> {
            documentRepository.settlePartial(s.userSeq(), s.resourceSeq(), truncated);
            outboxAppender.append(OutboxEvent.extracted(s.userSeq(), s.resourceSeq(), job.sourceAt(), false));
        });
        return settled ? Outcome.REQUEUED : Outcome.SKIPPED;
    }

    private boolean commit(Job job, Consumer<DocumentSource> write) {
        DocumentSource source = job.source();
        return commitIfCurrent(source, s -> {
            var current = documentRepository.lockIndex(source.userSeq(), source.resourceSeq());
            if (!job.writable().test(current)) {
                return false;
            }
            write.accept(s);
            return true;
        });
    }

    /**
     * 반영 직전에 내용이 그대로인지 확인 — 그 사이 새 내용이 올라왔으면 버린다(뒤따르는 내용 변경 이벤트가 처리).
     *
     * @param write 반영했으면 true
     */
    private boolean commitIfCurrent(DocumentSource source, Predicate<DocumentSource> write) {
        return Boolean.TRUE.equals(tx.execute(status -> {
            var current =
                    sourceReader.find(source.userSeq(), source.resourceSeq()).orElse(null);
            return current != null
                    && current.isLiveFile()
                    && Objects.equals(current.storageKey(), source.storageKey())
                    && write.test(source);
        }));
    }

    /** 로컬 임시 파일로 — 여기서 나는 예외는 스토리지 문제(재시도 대상) */
    private Path download(String storageKey) {
        try {
            Path file = Files.createTempFile("docai-", ".bin");
            try (InputStream content = storageService.getFileData(storageKey).content()) {
                Files.copy(content, file, StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException | RuntimeException e) {
                deleteQuietly(file);
                throw e;
            }
            return file;
        } catch (IOException e) {
            throw new UncheckedIOException("download failed: " + storageKey, e);
        }
    }

    private static void deleteQuietly(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            log.warn("[DocumentExtraction] temp file not deleted: {}", file, e);
        }
    }

    private static Duration elapsed(long startedNanos) {
        return Duration.ofNanos(System.nanoTime() - startedNanos);
    }
}
