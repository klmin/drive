package com.stowbase.common.outbox.model;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * 쌓을 이벤트 한 건 — ID 만 싣는다(thin). 컨슈머는 PG 에서 현재 상태를 다시 읽는다.
 *
 * @param userSeq 드라이브 소유자(이벤트 시점, 이동이면 이동 뒤 소유자). 메일은 사용자 범위로 처리하지 않아 0
 */
public record OutboxEvent(
        AggregateType aggregateType,
        long aggregateSeq,
        int userSeq,
        OutboxEventType eventType,
        Map<String, Object> payload) {

    public static final String FROM_USER_SEQ = "fromUserSeq";
    public static final String RESOURCE_SEQS = "resourceSeqs";
    public static final String SOURCE_AT = "sourceAt";
    public static final String REINDEX = "reindex";
    public static final String ACTOR_USER_SEQ = "actorUserSeq";

    public OutboxEvent {
        payload = payload == null ? Map.of() : Map.copyOf(payload);
    }

    public static OutboxEvent contentChanged(int userSeq, long resourceSeq) {
        return resource(userSeq, resourceSeq, OutboxEventType.CONTENT_CHANGED, Map.of());
    }

    public static OutboxEvent renamed(int userSeq, long resourceSeq) {
        return resource(userSeq, resourceSeq, OutboxEventType.RENAMED, Map.of());
    }

    public static OutboxEvent moved(int userSeq, long resourceSeq, int fromUserSeq) {
        return resource(userSeq, resourceSeq, OutboxEventType.MOVED, Map.of(FROM_USER_SEQ, fromUserSeq));
    }

    public static OutboxEvent trashed(int userSeq, long resourceSeq) {
        return resource(userSeq, resourceSeq, OutboxEventType.TRASHED, Map.of());
    }

    public static OutboxEvent restored(int userSeq, long resourceSeq) {
        return resource(userSeq, resourceSeq, OutboxEventType.RESTORED, Map.of());
    }

    /** 영구 삭제 — rootSeq 가 Kafka key, 실제로 지워진 리소스 전부를 payload 로 */
    public static OutboxEvent purged(int userSeq, long rootSeq, Collection<Long> resourceSeqs) {
        return resource(userSeq, rootSeq, OutboxEventType.PURGED, Map.of(RESOURCE_SEQS, List.copyOf(resourceSeqs)));
    }

    /** 계정 영구 삭제 — 그 사용자의 문서 전부 */
    public static OutboxEvent userPurged(int userSeq) {
        return new OutboxEvent(AggregateType.USER, userSeq, userSeq, OutboxEventType.PURGED, Map.of());
    }

    /**
     * @param sourceAt 원 이벤트(내용 변경) 발생 시각 — 검색 가능까지의 지연 측정용
     * @param reindex  같은 내용이 이미 색인됐어도 다시 색인할지(휴지통 복원)
     */
    public static OutboxEvent extracted(int userSeq, long resourceSeq, Instant sourceAt, boolean reindex) {
        return resource(
                userSeq,
                resourceSeq,
                OutboxEventType.EXTRACTED,
                Map.of(SOURCE_AT, sourceAt.toString(), REINDEX, reindex));
    }

    public static OutboxEvent quotaUsed(int userSeq, int actorUserSeq) {
        return new OutboxEvent(
                AggregateType.USER, userSeq, userSeq, OutboxEventType.QUOTA_USED, Map.of(ACTOR_USER_SEQ, actorUserSeq));
    }

    /** 보낼 메일이 있다는 신호 — 같은 테넌트·종류에서 하나만 보내면 된다 */
    public static OutboxEvent mailRequested(long mailSeq) {
        return new OutboxEvent(AggregateType.MAIL, mailSeq, 0, OutboxEventType.MAIL_REQUESTED, Map.of());
    }

    public static OutboxEvent thumbnailRequested(int userSeq, long resourceSeq) {
        return resource(userSeq, resourceSeq, OutboxEventType.THUMBNAIL_REQUESTED, Map.of());
    }

    private static OutboxEvent resource(
            int userSeq, long resourceSeq, OutboxEventType type, Map<String, Object> payload) {
        return new OutboxEvent(AggregateType.RESOURCE, resourceSeq, userSeq, type, payload);
    }
}
