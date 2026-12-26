package com.stowbase.content.docai.summary;

import com.stowbase.common.exception.ApiRuntimeException;
import com.stowbase.content.docai.exception.DocumentAiErrorCode;
import com.stowbase.content.docai.extract.DocumentChunk;
import com.stowbase.content.docai.extract.DocumentExtractionService;
import com.stowbase.content.docai.model.DocumentIndexState;
import com.stowbase.content.docai.repository.DocumentRepository;
import com.stowbase.content.docai.source.DocumentSource;
import com.stowbase.content.docai.source.DocumentSourceReader;
import com.stowbase.content.docai.source.LiveFileFinder;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 파일 요약 — PG 청크(본문)로 만들고 버전별로 캐시한다. S3 는 읽지 않는다(미추출이면 그 자리에서 추출 1회).
 * <p>
 * 권한(보기)은 컨트롤러가 확인한다. 여기 userSeq 는 파일이 있는 드라이브 소유자(공유받은 파일이면 공유한 사람)다.
 * 캐시는 (버전, 내용 key) 가 현재와 같을 때만 쓴다 — 덮어쓰기 업로드는 버전 번호가 그대로라 key 로 구분한다.
 */
@Slf4j
@RequiredArgsConstructor
public class DocumentSummaryService {

    private final DocumentSourceReader sourceReader;
    private final LiveFileFinder liveFileFinder;
    private final DocumentRepository documentRepository;
    private final DocumentExtractionService extractionService;
    private final DocumentSummarizer summarizer;
    private final TransactionTemplate tx;

    /** 있는 요약만 — 만들지 않는다 */
    public SummaryView find(int userSeq, long resourceSeq) {
        DocumentSource source = liveFileFinder.require(userSeq, resourceSeq);
        Optional<DocumentIndexState> state =
                documentRepository.findIndex(userSeq, resourceSeq).filter(s -> settled(s, source));
        Optional<SummaryView> unavailable = state.flatMap(DocumentSummaryService::unavailable);
        if (unavailable.isPresent()) {
            return unavailable.get();
        }
        return cached(source)
                .map(summary -> SummaryView.ready(
                        summary, state.map(DocumentIndexState::truncated).orElse(false)))
                .orElse(SummaryView.of(SummaryStatus.NOT_GENERATED));
    }

    /** 요약을 만든다 — 현재 내용의 요약이 이미 있으면 그것을 돌려준다(LLM 호출 없음) */
    public SummaryView generate(int userSeq, long resourceSeq, int requestUserSeq) {
        DocumentSource source = liveFileFinder.require(userSeq, resourceSeq);
        Optional<DocumentSummary> cached = cached(source);
        DocumentIndexState state = extractedState(source);
        Optional<SummaryView> unavailable = unavailable(state);
        if (unavailable.isPresent()) {
            return unavailable.get();
        }
        if (cached.isPresent()) {
            return SummaryView.ready(cached.get(), state.truncated());
        }

        List<DocumentChunk> chunks = documentRepository.findChunks(userSeq, resourceSeq, state.versionNumber());
        SummaryResult result;
        try {
            result = summarizer.summarize(source.name(), withoutOverlap(chunks));
        } catch (RuntimeException e) {
            log.warn("[DocumentSummary] summarize failed userSeq={} resourceSeq={}", userSeq, resourceSeq, e);
            throw ApiRuntimeException.type(DocumentAiErrorCode.SUMMARY_FAILED);
        }
        var summary = new DocumentSummary(
                userSeq,
                resourceSeq,
                state.versionNumber(),
                state.contentKey(),
                result.summary(),
                result.model(),
                summarizer.promptVersion(),
                result.inputTokens(),
                result.outputTokens(),
                requestUserSeq,
                Instant.now().truncatedTo(ChronoUnit.MICROS)); // PG timestamptz 정밀도 — 응답과 캐시 값이 같게
        // 요약하는 동안 내용이 바뀌었으면 저장하지 않는다(옛 내용 요약이 새 버전 캐시로 남지 않게) — 이번 응답으로만 돌려준다
        tx.executeWithoutResult(s -> {
            var current = sourceReader.find(userSeq, resourceSeq).orElse(null);
            if (current != null
                    && current.isLiveFile()
                    && Objects.equals(current.storageKey(), state.contentKey())
                    && sameText(state)) {
                documentRepository.saveSummary(summary);
            }
        });
        return SummaryView.ready(summary, state.truncated());
    }

    /** 요약하는 동안 같은 내용의 본문을 다시 추출했는지(백필) — 옛 본문의 요약이 캐시로 남지 않게 행을 잠그고 본다 */
    private boolean sameText(DocumentIndexState read) {
        return documentRepository
                .lockIndex(read.userSeq(), read.resourceSeq())
                .filter(s -> s.status().hasChunks() && s.textFormat() == read.textFormat())
                .isPresent();
    }

    private Optional<DocumentSummary> cached(DocumentSource source) {
        return documentRepository
                .findSummary(source.userSeq(), source.resourceSeq(), source.versionNumber())
                .filter(s -> s.contentKey().equals(source.storageKey())
                        && s.promptVersion().equals(summarizer.promptVersion()));
    }

    /** 현재 내용을 처리한 상태 — 아직이면 지금 추출한다(파이프라인보다 먼저 요약을 누른 경우) */
    private DocumentIndexState extractedState(DocumentSource source) {
        var state = documentRepository
                .findIndex(source.userSeq(), source.resourceSeq())
                .filter(s -> settled(s, source));
        if (state.isPresent()) {
            return state.get();
        }
        extractionService.extract(source.userSeq(), source.resourceSeq(), Instant.now());
        return documentRepository
                .findIndex(source.userSeq(), source.resourceSeq())
                .filter(s -> settled(s, source))
                // 추출 중 내용이 또 바뀌었다 — 다시 누르면 된다
                .orElseThrow(() -> ApiRuntimeException.type(DocumentAiErrorCode.SUMMARY_FAILED));
    }

    /** 더 추출할 것이 없다 — 끝났거나, OCR 을 요청해 두고 기다린다 */
    private static boolean settled(DocumentIndexState state, DocumentSource source) {
        return state.processed(source.storageKey()) || state.awaitingOcr(source.storageKey());
    }

    private static Optional<SummaryView> unavailable(DocumentIndexState state) {
        return switch (state.status()) {
            case UNSUPPORTED -> Optional.of(SummaryView.of(SummaryStatus.UNSUPPORTED));
            case TOO_LARGE -> Optional.of(SummaryView.of(SummaryStatus.TOO_LARGE));
            case FAILED -> Optional.of(SummaryView.of(SummaryStatus.EXTRACTION_FAILED));
            case PENDING -> Optional.of(SummaryView.of(SummaryStatus.RECOGNIZING));
            case EXTRACTED, INDEXED -> Optional.empty();
        };
    }

    /** 청크 겹침(overlap)을 걷어 낸 본문 조각 — LLM 에 같은 문장을 두 번 넣지 않는다 */
    public static List<String> withoutOverlap(List<DocumentChunk> chunks) {
        List<String> parts = new ArrayList<>(chunks.size());
        int coveredUntil = 0;
        for (DocumentChunk chunk : chunks) {
            int skip = Math.max(0, coveredUntil - chunk.charStart());
            String content = chunk.content();
            String part =
                    skip >= content.length() ? "" : content.substring(skip).strip();
            if (!part.isEmpty()) {
                parts.add(part);
            }
            coveredUntil = Math.max(coveredUntil, chunk.charEnd());
        }
        return parts;
    }
}
