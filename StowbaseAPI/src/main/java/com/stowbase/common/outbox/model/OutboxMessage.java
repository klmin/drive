package com.stowbase.common.outbox.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * 발행되는 메시지(Kafka value JSON) — outbox 행 그대로.
 *
 * @param outboxSeq  outbox seq — 컨슈머 로그·중복 추적용
 * @param occurredAt 이벤트 발생 시각(outbox register_date)
 */
public record OutboxMessage(
        long outboxSeq,
        AggregateType aggregateType,
        long aggregateSeq,
        int userSeq,
        OutboxEventType eventType,
        Map<String, Object> payload,
        Instant occurredAt) {

    public OutboxMessage {
        payload = payload == null ? Map.of() : payload;
    }

    /** Kafka key — 같은 대상 이벤트는 같은 파티션(순서 보장) */
    public String key() {
        return Long.toString(aggregateSeq);
    }

    /** 메시지에는 싣지 않는다 — aggregateType 으로 알 수 있다 */
    @JsonIgnore
    public boolean isUserAggregate() {
        return aggregateType == AggregateType.USER;
    }

    public Integer intPayload(String name) {
        return payload.get(name) instanceof Number n ? n.intValue() : null;
    }

    public boolean booleanPayload(String name) {
        return Boolean.TRUE.equals(payload.get(name));
    }

    public Instant instantPayload(String name, Instant fallback) {
        return payload.get(name) instanceof String s ? Instant.parse(s) : fallback;
    }

    /** payload 의 seq 목록 — 없으면 대상 seq 하나 */
    public List<Long> seqList(String name) {
        if (payload.get(name) instanceof Collection<?> values) {
            return values.stream().map(v -> ((Number) v).longValue()).toList();
        }
        return List.of(aggregateSeq);
    }
}
