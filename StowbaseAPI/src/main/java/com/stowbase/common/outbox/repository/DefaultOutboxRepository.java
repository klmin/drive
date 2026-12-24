package com.stowbase.common.outbox.repository;

import static com.stowbase.jooq.Tables.TB_OUTBOX_EVENT;

import com.stowbase.common.jooq.JooqBatches;
import com.stowbase.common.outbox.model.OutboxEvent;
import com.stowbase.common.outbox.model.OutboxMessage;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.jooq.DSLContext;
import org.jooq.JSONB;
import org.springframework.stereotype.Repository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * tb_outbox_event(jOOQ). 전역 대기열이라 테넌트 조건이 없다 — 행 자체가 user_seq 를 싣고 컨슈머가 그 사용자 범위로만 처리한다.
 */
@Repository
@RequiredArgsConstructor
public class DefaultOutboxRepository implements OutboxRepository {

    private static final TypeReference<Map<String, Object>> PAYLOAD = new TypeReference<>() {};

    private final DSLContext dsl;
    private final JsonMapper jsonMapper;

    @Override
    public void insertAll(Collection<OutboxEvent> events, Instant now) {
        JooqBatches.insert(dsl, new ArrayList<>(events), e -> {
            var record = dsl.newRecord(TB_OUTBOX_EVENT);
            record.setAggregateType(e.aggregateType());
            record.setAggregateSeq(e.aggregateSeq());
            record.setUserSeq(e.userSeq());
            record.setEventType(e.eventType());
            record.setPayload(JSONB.valueOf(jsonMapper.writeValueAsString(e.payload())));
            record.setRegisterDate(now);
            return record;
        });
    }

    @Override
    public List<OutboxMessage> findUnpublished(int limit) {
        return dsl.selectFrom(TB_OUTBOX_EVENT)
                .where(TB_OUTBOX_EVENT.PUBLISHED_DATE.isNull())
                .orderBy(TB_OUTBOX_EVENT.OUTBOX_SEQ)
                .limit(limit)
                .fetch(r -> new OutboxMessage(
                        r.getOutboxSeq(),
                        r.getAggregateType(),
                        r.getAggregateSeq(),
                        r.getUserSeq(),
                        r.getEventType(),
                        jsonMapper.readValue(r.getPayload().data(), PAYLOAD),
                        r.getRegisterDate()));
    }

    @Override
    public int markPublished(Collection<Long> outboxSeqs, Instant now) {
        if (outboxSeqs.isEmpty()) {
            return 0;
        }
        return dsl.update(TB_OUTBOX_EVENT)
                .set(TB_OUTBOX_EVENT.PUBLISHED_DATE, now)
                .where(TB_OUTBOX_EVENT.OUTBOX_SEQ.in(outboxSeqs))
                .execute();
    }

    @Override
    public int deletePublishedBefore(Instant threshold, int limit) {
        var targets = dsl.select(TB_OUTBOX_EVENT.OUTBOX_SEQ)
                .from(TB_OUTBOX_EVENT)
                .where(TB_OUTBOX_EVENT.PUBLISHED_DATE.lt(threshold))
                .limit(limit);
        return dsl.deleteFrom(TB_OUTBOX_EVENT)
                .where(TB_OUTBOX_EVENT.OUTBOX_SEQ.in(targets))
                .execute();
    }

    @Override
    public long countUnpublished() {
        return dsl.fetchCount(TB_OUTBOX_EVENT, TB_OUTBOX_EVENT.PUBLISHED_DATE.isNull());
    }
}
