package com.thinkfree.drive.pii.backfill;

import com.thinkfree.drive.outbox.model.OutboxEvent;
import com.thinkfree.drive.outbox.service.OutboxAppender;
import com.thinkfree.drive.partition.PartitionKey;
import com.thinkfree.drive.pii.query.PiiQueryRepository;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 기존 파일 검사(백필) — 지금 내용에 결과가 없는 파일을 outbox 에 CONTENT_CHANGED 로 쌓는다. 이후는 평소 흐름과 같다.
 * <ul>
 *   <li>이미 본문이 있는 파일은 추출기가 다시 추출하지 않고 추출 완료 이벤트만 다시 쌓는다 — 검사만 돈다</li>
 *   <li>페이지(키셋)마다 짧은 트랜잭션. 각 단계가 PG 현재 상태로 다시 판단하므로 여러 번 눌러도 안전하다</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name = "drive.document.enabled", havingValue = "true")
public class PiiBackfillService {

    static final int PAGE_SIZE = 1_000;

    private final PiiQueryRepository queryRepository;
    private final OutboxAppender outboxAppender;
    private final TransactionTemplate tx;

    /** 비동기 시작 — 큰 테넌트에서 관리자 요청이 시간 초과되지 않게 */
    @Async
    public void enqueueTenantAsync(int tenantSeq) {
        enqueueTenant(tenantSeq);
    }

    /** @return 쌓은 이벤트 수 */
    public long enqueueTenant(int tenantSeq) {
        long total = 0;
        PartitionKey after = null;
        while (true) {
            List<PartitionKey> page = queryRepository.findUnscannedFilesOfTenant(tenantSeq, after, PAGE_SIZE);
            if (page.isEmpty()) {
                break;
            }
            tx.executeWithoutResult(s -> outboxAppender.appendAll(page.stream()
                    .map(f -> OutboxEvent.contentChanged(f.sharedByUserSeq(), f.resourceSeq()))
                    .toList()));
            total += page.size();
            after = page.getLast();
            if (page.size() < PAGE_SIZE) {
                break;
            }
        }
        log.info("[PiiBackfill] tenantSeq={} enqueued={}", tenantSeq, total);
        return total;
    }
}
