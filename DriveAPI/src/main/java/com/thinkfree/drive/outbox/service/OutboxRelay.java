package com.thinkfree.drive.outbox.service;

import com.thinkfree.drive.outbox.OutboxActivation;
import com.thinkfree.drive.outbox.model.OutboxMessage;
import com.thinkfree.drive.outbox.properties.OutboxProperty;
import com.thinkfree.drive.outbox.publisher.OutboxPublisher;
import com.thinkfree.drive.outbox.repository.OutboxRepository;
import com.thinkfree.drive.scheduler.annotation.ConditionalOnBatchScheduler;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Instant;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * outbox → 브로커 relay. ShedLock 으로 한 WAS 만 돈다 — 발행 순서가 outbox_seq 순서로 유지된다.
 * <p>
 * 읽기·발행·마킹 순서라 마킹 전에 죽으면 같은 행을 다시 보낸다(at-least-once). 컨슈머는 ID 만 받아 PG 현재 상태로 처리하므로 중복에 멱등이다.
 * 발행 중에는 DB 트랜잭션을 잡지 않는다(읽기·마킹만 각각 짧은 트랜잭션).
 */
@Slf4j
@Component
@ConditionalOnBatchScheduler
@ConditionalOnExpression(OutboxActivation.EXPRESSION)
public class OutboxRelay {

    private static final int PURGE_BATCH_SIZE = 5_000;

    private final OutboxRepository outboxRepository;
    private final OutboxPublisher outboxPublisher;
    private final OutboxProperty property;
    private final TransactionTemplate tx;
    private final Counter publishedCounter;

    public OutboxRelay(
            OutboxRepository outboxRepository,
            OutboxPublisher outboxPublisher,
            OutboxProperty property,
            TransactionTemplate tx,
            MeterRegistry meterRegistry) {
        this.outboxRepository = outboxRepository;
        this.outboxPublisher = outboxPublisher;
        this.property = property;
        this.tx = tx;
        this.publishedCounter = Counter.builder("drive.outbox.published")
                .description("Kafka 로 발행한 outbox 이벤트 수")
                .register(meterRegistry);
        Gauge.builder("drive.outbox.unpublished", outboxRepository, OutboxRepository::countUnpublished)
                .description("미발행 outbox 이벤트 수")
                .register(meterRegistry);
    }

    /**
     * 공통 기본값(lockAtLeastFor 30s)을 쓰면 relay 가 30초에 한 번으로 묶여 파이프라인 지연이 단계마다 30초씩 늘어난다 — 0 으로 둔다.
     * 실행 중에는 락을 쥐고 있으므로 여러 WAS 가 동시에 돌지 않는 것(발행 순서)은 그대로다.
     */
    @Scheduled(fixedDelayString = "${drive.outbox.relay-interval:1s}")
    @SchedulerLock(name = "outboxRelay", lockAtMostFor = "PT2M", lockAtLeastFor = "PT0S")
    public void relay() {
        relayDue();
    }

    /**
     * 미발행 행이 없거나 시간 예산이 지날 때까지 묶음 단위로 발행한다.
     *
     * @return 발행한 행 수
     */
    public int relayDue() {
        Instant deadline = Instant.now().plus(property.relayTimeBudget());
        int published = 0;
        while (Instant.now().isBefore(deadline)) {
            List<OutboxMessage> batch = tx.execute(s -> outboxRepository.findUnpublished(property.relayBatchSize()));
            if (batch == null || batch.isEmpty()) {
                break;
            }
            outboxPublisher.publish(batch);
            List<Long> seqs = batch.stream().map(OutboxMessage::outboxSeq).toList();
            tx.executeWithoutResult(s -> outboxRepository.markPublished(seqs, Instant.now()));
            published += batch.size();
            publishedCounter.increment(batch.size());
            if (batch.size() < property.relayBatchSize()) {
                break;
            }
        }
        return published;
    }

    /** 발행된 지 보관 기간이 지난 행 정리 — 하루 한 번(새벽) */
    @Scheduled(cron = "0 40 4 * * *")
    @SchedulerLock(name = "outboxPurgePublished", lockAtMostFor = "PT30M")
    public void purgePublished() {
        Instant threshold = Instant.now().minus(property.retention());
        int total = 0;
        int deleted;
        do {
            deleted = tx.execute(s -> outboxRepository.deletePublishedBefore(threshold, PURGE_BATCH_SIZE));
            total += deleted;
        } while (deleted == PURGE_BATCH_SIZE);
        if (total > 0) {
            log.info("[OutboxRelay] purged published events: {}", total);
        }
    }
}
