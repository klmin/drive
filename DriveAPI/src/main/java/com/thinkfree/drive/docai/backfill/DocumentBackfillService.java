package com.thinkfree.drive.docai.backfill;

import com.thinkfree.drive.docai.source.DocumentSourceReader;
import com.thinkfree.drive.docai.source.FileRef;
import com.thinkfree.drive.outbox.model.OutboxEvent;
import com.thinkfree.drive.outbox.service.OutboxAppender;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 백필 — 테넌트의 기존 파일을 outbox 에 CONTENT_CHANGED 로 쌓는다(설계 §7 Phase 1). 이후는 평소 파이프라인과 같다.
 * 페이지(키셋)마다 짧은 트랜잭션. 이미 같은 내용을 처리한 파일은 추출기가 건너뛰므로 여러 번 돌려도 안전하다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name = "drive.document.enabled", havingValue = "true")
public class DocumentBackfillService {

    static final int PAGE_SIZE = 1_000;

    private final DocumentSourceReader sourceReader;
    private final OutboxAppender outboxAppender;
    private final TransactionTemplate tx;

    /** 비동기 시작 — 관리자 요청이 큰 테넌트에서 시간 초과되지 않게 */
    @Async
    public void enqueueTenantAsync(Integer tenantSeq) {
        enqueueTenant(tenantSeq);
    }

    /** @return 쌓은 이벤트 수 */
    public long enqueueTenant(Integer tenantSeq) {
        long total = 0;
        FileRef after = null;
        while (true) {
            List<FileRef> page = sourceReader.findLiveFilesOfTenant(tenantSeq, after, PAGE_SIZE);
            if (page.isEmpty()) {
                break;
            }
            tx.executeWithoutResult(s -> outboxAppender.appendAll(page.stream()
                    .map(f -> OutboxEvent.contentChanged(f.userSeq(), f.resourceSeq()))
                    .toList()));
            total += page.size();
            after = page.getLast();
            if (page.size() < PAGE_SIZE) {
                break;
            }
        }
        log.info("[DocumentBackfill] tenantSeq={} enqueued={}", tenantSeq, total);
        return total;
    }
}
