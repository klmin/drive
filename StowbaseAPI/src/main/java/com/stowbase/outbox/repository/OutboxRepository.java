package com.thinkfree.drive.outbox.repository;

import com.thinkfree.drive.outbox.model.OutboxEvent;
import com.thinkfree.drive.outbox.model.OutboxMessage;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

public interface OutboxRepository {

    /** 여러 건을 한 번에 넣는다(호출부 트랜잭션) */
    void insertAll(Collection<OutboxEvent> events, Instant now);

    /** 미발행 행을 outbox_seq 순서로 */
    List<OutboxMessage> findUnpublished(int limit);

    int markPublished(Collection<Long> outboxSeqs, Instant now);

    /** 발행된 지 오래된 행을 최대 limit 개 지운다 */
    int deletePublishedBefore(Instant threshold, int limit);

    long countUnpublished();
}
