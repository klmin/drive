package com.thinkfree.drive.docai.extract;

import com.thinkfree.drive.docai.config.DocumentAiProperty;
import com.thinkfree.drive.docai.metrics.DocumentAiMetrics;
import com.thinkfree.drive.docai.model.DocumentIndexState;
import com.thinkfree.drive.docai.model.DocumentIndexStatus;
import com.thinkfree.drive.docai.repository.DocumentRepository;
import com.thinkfree.drive.docai.source.DocumentSource;
import com.thinkfree.drive.docai.source.DocumentSourceReader;
import com.thinkfree.drive.docai.tenant.DocumentAiTenantPolicy;
import com.thinkfree.drive.malware.exception.MalwareBlockedException;
import com.thinkfree.drive.outbox.model.OutboxEvent;
import com.thinkfree.drive.outbox.service.OutboxAppender;
import com.thinkfree.drive.storage.service.StorageService;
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
import java.util.function.Consumer;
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
 *   <li>파일 자체 문제(형식·크기·손상·암호·시간 초과·빈 본문)는 상태로 남기고 끝낸다 — 재시도해도 같다</li>
 *   <li>스토리지·DB 장애는 예외로 던져 컨슈머 재시도(지수 백오프) → DLQ</li>
 *   <li>다운로드·추출 동안 DB 트랜잭션을 잡지 않는다. 반영 트랜잭션에서 내용이 그대로인지 다시 보고, 바뀌었으면 버린다(새 이벤트가 처리)</li>
 * </ul>
 */
@Slf4j
@RequiredArgsConstructor
public class DocumentExtractionService {

    /** 악성코드 안전망에 막힌 파일의 실패 사유 */
    static final String MALWARE = "MALWARE";

    public enum Outcome {
        EXTRACTED,
        REQUEUED,
        UNAVAILABLE,
        SKIPPED
    }

    private final DocumentSourceReader sourceReader;
    private final DocumentRepository documentRepository;
    private final DocumentAiTenantPolicy tenantPolicy;
    private final StorageService storageService;
    private final TextExtractor textExtractor;
    private final Chunker chunker;
    private final OutboxAppender outboxAppender;
    private final TransactionTemplate tx;
    private final DocumentAiProperty.Extract limits;
    private final DocumentAiMetrics metrics;

    /**
     * @param sourceAt 원 이벤트 발생 시각 — 검색 가능까지 지연 측정용으로 다음 단계에 넘긴다
     */
    public Outcome extract(int userSeq, long resourceSeq, Instant sourceAt) {
        DocumentSource source = sourceReader.find(userSeq, resourceSeq).orElse(null);
        // 없어졌거나 휴지통·폴더 — 색인 정리는 메타 이벤트가 한다
        if (source == null || !source.isLiveFile() || source.storageKey() == null) {
            return Outcome.SKIPPED;
        }
        if (!tenantPolicy.needsText(source.tenantSeq())) {
            return Outcome.SKIPPED;
        }
        var state = documentRepository.findIndex(userSeq, resourceSeq);
        if (state.map(s -> s.hasChunksOf(source.storageKey())).orElse(false)) {
            boolean queued = commitIfCurrent(
                    source,
                    s -> outboxAppender.append(OutboxEvent.extracted(s.userSeq(), s.resourceSeq(), sourceAt, false)));
            return queued ? Outcome.REQUEUED : Outcome.SKIPPED;
        }
        if (state.map(s -> s.processed(source.storageKey())).orElse(false)) {
            return Outcome.SKIPPED;
        }
        int attempt = state.filter(s -> s.contentKey().equals(source.storageKey()))
                        .map(DocumentIndexState::attempt)
                        .orElse(0)
                + 1;

        String ext = source.ext() == null ? null : source.ext().toLowerCase(Locale.ROOT);
        if (!limits.supports(ext)) {
            return unavailable(source, DocumentIndexStatus.UNSUPPORTED, null, attempt, ext, "unsupported");
        }
        if (source.sizeByte() > limits.maxFileSize().toBytes()) {
            return unavailable(source, DocumentIndexStatus.TOO_LARGE, null, attempt, ext, "too_large");
        }

        Path file;
        try {
            file = download(source.storageKey());
        } catch (MalwareBlockedException e) { // 감염 파일은 파서(Tika)에 넣지 않는다 — 재시도 대상도 아니다
            return unavailable(source, DocumentIndexStatus.FAILED, MALWARE, attempt, ext, "malware");
        }
        long started = System.nanoTime();
        try {
            ExtractedText text = textExtractor.extract(file, ext);
            if (text.isBlank()) { // 스캔본 PDF 등 — 글자가 그림으로만 있다
                return unavailable(source, DocumentIndexStatus.FAILED, "EMPTY_TEXT", attempt, ext, "empty", started);
            }
            List<DocumentChunk> chunks = chunker.split(text);
            metrics.extracted(ext, text.truncated() ? "truncated" : "ok", elapsed(started));
            boolean saved = commitIfCurrent(source, s -> {
                documentRepository.saveExtracted(s, chunks, text.text().length(), text.truncated(), attempt);
                outboxAppender.append(OutboxEvent.extracted(s.userSeq(), s.resourceSeq(), sourceAt, false));
            });
            return saved ? Outcome.EXTRACTED : Outcome.SKIPPED;
        } catch (ExtractionException e) {
            log.info(
                    "[DocumentExtraction] failed userSeq={} resourceSeq={} ext={} reason={}",
                    userSeq,
                    resourceSeq,
                    ext,
                    e.failReason());
            return unavailable(
                    source,
                    DocumentIndexStatus.FAILED,
                    e.failReason(),
                    attempt,
                    ext,
                    e.getReason().name().toLowerCase(Locale.ROOT),
                    started);
        } finally {
            deleteQuietly(file);
        }
    }

    private Outcome unavailable(
            DocumentSource source, DocumentIndexStatus status, String reason, int attempt, String ext, String outcome) {
        return unavailable(source, status, reason, attempt, ext, outcome, System.nanoTime());
    }

    private Outcome unavailable(
            DocumentSource source,
            DocumentIndexStatus status,
            String reason,
            int attempt,
            String ext,
            String outcome,
            long started) {
        metrics.extracted(ext, outcome, elapsed(started));
        commitIfCurrent(source, s -> documentRepository.saveUnavailable(s, status, reason, attempt));
        return Outcome.UNAVAILABLE;
    }

    /** 반영 직전에 내용이 그대로인지 확인 — 그 사이 새 내용이 올라왔으면 버린다(뒤따르는 내용 변경 이벤트가 처리) */
    private boolean commitIfCurrent(DocumentSource source, Consumer<DocumentSource> write) {
        return Boolean.TRUE.equals(tx.execute(status -> {
            var current =
                    sourceReader.find(source.userSeq(), source.resourceSeq()).orElse(null);
            if (current == null
                    || !current.isLiveFile()
                    || !Objects.equals(current.storageKey(), source.storageKey())) {
                return false;
            }
            write.accept(source);
            return true;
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
