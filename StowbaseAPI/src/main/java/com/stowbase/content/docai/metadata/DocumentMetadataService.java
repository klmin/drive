package com.stowbase.content.docai.metadata;

import com.stowbase.common.outbox.model.OutboxEvent;
import com.stowbase.common.outbox.model.OutboxMessage;
import com.stowbase.common.outbox.service.OutboxAppender;
import com.stowbase.content.docai.index.IndexedFile;
import com.stowbase.content.docai.index.SearchIndex;
import com.stowbase.content.docai.label.DocumentLabelLookup;
import com.stowbase.content.docai.metrics.DocumentAiMetrics;
import com.stowbase.content.docai.model.DocumentIndexState;
import com.stowbase.content.docai.repository.DocumentRepository;
import com.stowbase.content.docai.source.DocumentSource;
import com.stowbase.content.docai.source.DocumentSourceReader;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 메타 갱신기(metadata 토픽) — 이름 변경·이동·휴지통·복원·영구 삭제를 색인에 반영한다. 추출 적체와 따로 돌아 삭제가 수 초 안에 반영된다.
 * <ul>
 *   <li>휴지통: 색인에서만 지운다(PG 청크는 남겨 복원 때 Tika 없이 재색인)</li>
 *   <li>복원: 청크가 있으면 extracted(reindex) 를, 없으면 내용 변경을 다시 쌓는다</li>
 *   <li>영구 삭제: 색인 + PG 원본(상태·청크·요약)</li>
 *   <li>소유자가 바뀐 이동: PG 행을 새 소유자로 옮기고, 아직 색인·분류 전이던 파일은 새 소유자로 다시 쌓는다
 *       (진행 중이던 추출·색인·분류는 옛 소유자 기준으로 읽다가 건너뛰므로)</li>
 * </ul>
 * 이벤트에 상태를 싣지 않으므로 처리 시점의 PG 상태가 기준이다 — 중복·역순 도착에도 결과가 같다.
 */
@Slf4j
@RequiredArgsConstructor
public class DocumentMetadataService {

    private final DocumentSourceReader sourceReader;
    private final DocumentRepository documentRepository;
    private final SearchIndex searchIndex;
    private final OutboxAppender outboxAppender;
    private final TransactionTemplate tx;
    private final DocumentAiMetrics metrics;
    private final DocumentLabelLookup labelLookup;

    public void apply(OutboxMessage message) {
        long started = System.nanoTime();
        int userSeq = message.userSeq();
        long seq = message.aggregateSeq();
        switch (message.eventType()) {
            case RENAMED -> renamed(userSeq, seq);
            case MOVED -> moved(userSeq, seq, valueOr(message.intPayload(OutboxEvent.FROM_USER_SEQ), userSeq));
            case TRASHED -> trashed(userSeq, seq);
            case RESTORED -> restored(userSeq, seq);
            case PURGED -> {
                if (message.isUserAggregate()) {
                    purgedUser(userSeq);
                } else {
                    purged(userSeq, message.seqList(OutboxEvent.RESOURCE_SEQS));
                }
            }
            default -> log.warn("[DocumentMetadata] unexpected event on metadata topic: {}", message);
        }
        metrics.metadataApplied(message.eventType().name(), Duration.ofNanos(System.nanoTime() - started));
    }

    private void renamed(int userSeq, long seq) {
        sourceReader
                .find(userSeq, seq)
                .filter(DocumentSource::isLiveFile)
                .ifPresent(source -> searchIndex.updateFileMeta(IndexedFile.of(source, null)));
    }

    private void moved(int userSeq, long seq, int fromUserSeq) {
        DocumentSource source = sourceReader.find(userSeq, seq).orElse(null);
        if (source == null) {
            return;
        }
        boolean ownerChanged = fromUserSeq != userSeq;
        if (source.isFile()) {
            if (ownerChanged) {
                transferOwner(fromUserSeq, userSeq, List.of(seq));
            }
            if (!source.deleted()) {
                searchIndex.updateFileMeta(IndexedFile.of(source, null));
            }
            return;
        }
        if (ownerChanged) {
            String folderPath = sourceReader.findFolderPath(userSeq, seq).orElse(null);
            if (folderPath != null) {
                transferOwner(fromUserSeq, userSeq, sourceReader.findFileSeqsUnder(userSeq, folderPath, false));
            }
        }
        searchIndex.moveSubtree(seq, source.ancestorSeqs(), userSeq);
    }

    /** 소유자 이전 — PG 행 이동 + 색인·분류 전이던 파일은 새 소유자로 다시 쌓기(한 트랜잭션) */
    private void transferOwner(int fromUserSeq, int toUserSeq, List<Long> fileSeqs) {
        if (fileSeqs.isEmpty()) {
            return;
        }
        tx.executeWithoutResult(s -> {
            documentRepository.changeOwner(fromUserSeq, toUserSeq, fileSeqs);
            outboxAppender.appendAll(requeue(toUserSeq, fileSeqs, false));
        });
    }

    private void trashed(int userSeq, long seq) {
        var source = sourceReader.find(userSeq, seq);
        if (source.isPresent() && !source.get().deleted()) {
            return; // 그 사이 복원됨 — 늦게 온(다시 넣은) 휴지통 이벤트가 살아 있는 파일을 지우지 않게
        }
        boolean folder = source.map(s -> !s.isFile()).orElse(true); // 이미 영구 삭제돼 종류를 모르면 둘 다
        searchIndex.deleteResources(List.of(seq));
        if (folder) {
            searchIndex.deleteSubtree(seq);
        }
    }

    private void restored(int userSeq, long seq) {
        DocumentSource source = sourceReader.find(userSeq, seq).orElse(null);
        if (source == null || source.deleted()) {
            return;
        }
        List<Long> fileSeqs = source.isFile()
                ? List.of(seq)
                : sourceReader
                        .findFolderPath(userSeq, seq)
                        .map(path -> sourceReader.findFileSeqsUnder(userSeq, path, false))
                        .orElse(List.of());
        if (!fileSeqs.isEmpty()) {
            tx.executeWithoutResult(s -> outboxAppender.appendAll(requeue(userSeq, fileSeqs, true)));
        }
    }

    /**
     * 다시 처리할 이벤트 — 청크가 있으면 색인 단계(extracted), 처리한 적이 없으면 추출부터(내용 변경). OCR 대기(PENDING)는 대기열에 그대로 있고, 저장해 둔 본문이 있으면 민감정보만 다시 검사한다.
     * 행을 잠그고 본다 — OCR 워커가 그 행을 빼는 중이면 끝난 뒤의 상태로 판단한다.
     *
     * @param includeIndexed 이미 색인된 파일도 다시 색인할지(복원: 휴지통 때 색인에서 지웠다)
     */
    private List<OutboxEvent> requeue(int userSeq, List<Long> fileSeqs, boolean includeIndexed) {
        Instant now = Instant.now();
        Set<Long> unlabelled = labelLookup.unlabelled(userSeq, fileSeqs);
        List<OutboxEvent> events = new ArrayList<>();
        for (long fileSeq : fileSeqs) {
            DocumentIndexState state =
                    documentRepository.lockIndex(userSeq, fileSeq).orElse(null);
            if (state == null) {
                events.add(OutboxEvent.contentChanged(userSeq, fileSeq));
            } else if (state.hasText()
                    && (includeIndexed || state.embeddingModel() == null || unlabelled.contains(fileSeq))) {
                // 분류만 밀린 파일이면 색인기는 건너뛴다(이미 INDEXED)
                events.add(OutboxEvent.extracted(userSeq, fileSeq, now, includeIndexed));
            }
        }
        return events;
    }

    /** 원본(PG 본문)을 먼저 지운다 — 색인이 죽어 있어 재시도를 다 써도 본문이 PG 에 남지 않게 */
    private void purged(int userSeq, List<Long> resourceSeqs) {
        tx.executeWithoutResult(s -> documentRepository.deleteAll(userSeq, resourceSeqs));
        searchIndex.deleteResources(resourceSeqs);
    }

    private void purgedUser(int userSeq) {
        tx.executeWithoutResult(s -> documentRepository.deleteAllOfUser(userSeq));
        searchIndex.deleteByOwner(userSeq);
    }

    private static int valueOr(Integer value, int fallback) {
        return value == null ? fallback : value;
    }
}
