package com.thinkfree.drive.auditlog.store;

import static com.thinkfree.drive.jooq.Tables.TB_AUDIT_LOG;

import com.thinkfree.drive.global.jooq.JooqBatches;
import com.thinkfree.drive.jooq.tables.records.TbAuditLogRecord;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

/** tb_audit_log. 조회는 언제나 테넌트나 계정을 받는다 */
@Repository
@RequiredArgsConstructor
public class AuditLogRepository {

    private final DSLContext dsl;

    public void insertAll(List<TbAuditLogRecord> logs) {
        for (int from = 0; from < logs.size(); from += JooqBatches.CHUNK_SIZE) {
            dsl.batchInsert(logs.subList(from, Math.min(from + JooqBatches.CHUNK_SIZE, logs.size())))
                    .execute();
        }
    }

    public long count(int tenantSeq, Filter filter) {
        return dsl.fetchCount(TB_AUDIT_LOG, matches(tenantSeq, filter));
    }

    /** 최신순 */
    public List<TbAuditLogRecord> findPage(int tenantSeq, Filter filter, long offset, int limit) {
        return dsl.selectFrom(TB_AUDIT_LOG)
                .where(matches(tenantSeq, filter))
                .orderBy(TB_AUDIT_LOG.OCCURRED_DATE.desc(), TB_AUDIT_LOG.AUDIT_LOG_SEQ.desc())
                .offset(offset)
                .limit(limit)
                .fetch();
    }

    /** 최신순으로 {@code last} 다음부터. 처음이면 null */
    public List<TbAuditLogRecord> findAfter(int tenantSeq, Filter filter, TbAuditLogRecord last, int limit) {
        Condition afterLast = last == null
                ? DSL.noCondition()
                : DSL.row(TB_AUDIT_LOG.OCCURRED_DATE, TB_AUDIT_LOG.AUDIT_LOG_SEQ)
                        .lt(last.getOccurredDate(), last.getAuditLogSeq());
        return findPage(tenantSeq, filter.and(afterLast), 0, limit);
    }

    /** 계정의 접속 기록, 최신순으로 {@code beforeSeq} 다음부터. 처음이면 null */
    public List<TbAuditLogRecord> findByAccount(int accountSeq, Long beforeSeq, int limit) {
        return dsl.selectFrom(TB_AUDIT_LOG)
                .where(TB_AUDIT_LOG.ACCOUNT_SEQ.eq(accountSeq))
                .and(beforeSeq == null ? DSL.noCondition() : TB_AUDIT_LOG.AUDIT_LOG_SEQ.lt(beforeSeq))
                .orderBy(TB_AUDIT_LOG.AUDIT_LOG_SEQ.desc())
                .limit(limit)
                .fetch();
    }

    public int deleteOccurredBefore(Instant threshold, int limit) {
        var expired = dsl.select(TB_AUDIT_LOG.AUDIT_LOG_SEQ)
                .from(TB_AUDIT_LOG)
                .where(TB_AUDIT_LOG.OCCURRED_DATE.lt(threshold))
                .limit(limit);
        return dsl.deleteFrom(TB_AUDIT_LOG)
                .where(TB_AUDIT_LOG.AUDIT_LOG_SEQ.in(expired))
                .execute();
    }

    private static Condition matches(int tenantSeq, Filter filter) {
        return TB_AUDIT_LOG.TENANT_SEQ.eq(tenantSeq).and(filter.condition());
    }

    /** 조회 조건 — 비운(null) 값은 거르지 않는다 */
    public record Filter(Condition condition) {

        public static Filter of(
                String actorEmail,
                Instant from,
                Instant to,
                String eventCategory,
                Collection<String> eventTypes,
                String channel,
                String outcomeStatus) {
            var t = TB_AUDIT_LOG;
            return new Filter(DSL.and(
                    actorEmail == null ? DSL.noCondition() : t.ACTOR_EMAIL.containsIgnoreCase(actorEmail),
                    from == null ? DSL.noCondition() : t.OCCURRED_DATE.ge(from),
                    to == null ? DSL.noCondition() : t.OCCURRED_DATE.lt(to),
                    eventCategory == null ? DSL.noCondition() : t.EVENT_CATEGORY.eq(eventCategory),
                    eventTypes.isEmpty() ? DSL.noCondition() : t.EVENT_TYPE.in(eventTypes),
                    channel == null ? DSL.noCondition() : t.CHANNEL.eq(channel),
                    outcomeStatus == null ? DSL.noCondition() : t.OUTCOME_STATUS.eq(outcomeStatus)));
        }

        private Filter and(Condition other) {
            return new Filter(condition.and(other));
        }
    }
}
