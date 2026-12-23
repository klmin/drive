package com.thinkfree.drive.email.queue;

import static com.thinkfree.drive.jooq.Tables.TB_MAIL;
import static com.thinkfree.drive.jooq.Tables.TB_OUTBOX_EVENT;
import static org.jooq.impl.DSL.inline;
import static org.jooq.impl.DSL.min;
import static org.jooq.impl.DSL.notExists;
import static org.jooq.impl.DSL.selectOne;

import com.thinkfree.drive.global.jooq.JooqBatches;
import com.thinkfree.drive.outbox.model.AggregateType;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Record1;
import org.springframework.stereotype.Repository;

/** tb_mail — 전역 대기열이라 테넌트 조건이 없다. 행이 tenant_seq 를 싣고 워커가 그 테넌트의 SMTP 로만 보낸다 */
@Repository
@RequiredArgsConstructor
public class MailRepository {

    /** 값을 그대로 쓴다 — 바인드 변수면 일반 계획(plan_cache_mode)이 부분 인덱스 idx_mail_pending 을 쓰지 못한다 */
    private static final Condition IS_PENDING = TB_MAIL.STATUS.eq(inline(MailStatus.PENDING, TB_MAIL.STATUS));

    private final DSLContext dsl;

    /** @return 넣은 순서대로의 mail_seq */
    public List<Long> insertAll(List<NewMail> mails, Instant now) {
        List<Long> seqs = new ArrayList<>(mails.size());
        for (int from = 0; from < mails.size(); from += JooqBatches.CHUNK_SIZE) {
            var insert = dsl.insertInto(
                    TB_MAIL,
                    TB_MAIL.TENANT_SEQ,
                    TB_MAIL.MAIL_TYPE,
                    TB_MAIL.PAYLOAD,
                    TB_MAIL.STATUS,
                    TB_MAIL.NEXT_ATTEMPT_DATE,
                    TB_MAIL.EXPIRE_DATE,
                    TB_MAIL.REGISTER_DATE,
                    TB_MAIL.UPDATE_DATE);
            for (NewMail m : mails.subList(from, Math.min(from + JooqBatches.CHUNK_SIZE, mails.size()))) {
                insert = insert.values(
                        m.lane().tenantSeq(),
                        m.lane().type(),
                        m.payload(),
                        MailStatus.PENDING,
                        now,
                        m.expireAt(),
                        now,
                        now);
            }
            seqs.addAll(insert.returning(TB_MAIL.MAIL_SEQ).fetch(TB_MAIL.MAIL_SEQ));
        }
        return seqs;
    }

    public Optional<MailLane> findLane(long mailSeq) {
        return dsl.select(TB_MAIL.TENANT_SEQ, TB_MAIL.MAIL_TYPE)
                .from(TB_MAIL)
                .where(TB_MAIL.MAIL_SEQ.eq(mailSeq))
                .fetchOptional(r -> new MailLane(r.value1(), r.value2()));
    }

    /** 시각이 된 메일 하나를 꺼내며 시도 횟수를 올리고 다음 시각을 임대 끝으로 미룬다 */
    public Optional<PendingMail> claimNext(MailLane lane, Instant leaseUntil, Instant now) {
        var next = dsl.select(TB_MAIL.MAIL_SEQ)
                .from(TB_MAIL)
                .where(TB_MAIL.TENANT_SEQ.eq(lane.tenantSeq()))
                .and(TB_MAIL.MAIL_TYPE.eq(lane.type()))
                .and(IS_PENDING)
                .and(TB_MAIL.NEXT_ATTEMPT_DATE.le(now))
                .orderBy(TB_MAIL.NEXT_ATTEMPT_DATE, TB_MAIL.MAIL_SEQ)
                .limit(1)
                .forUpdate()
                .skipLocked();
        return dsl.update(TB_MAIL)
                .set(TB_MAIL.ATTEMPT, TB_MAIL.ATTEMPT.plus(1))
                .set(TB_MAIL.NEXT_ATTEMPT_DATE, leaseUntil)
                .set(TB_MAIL.UPDATE_DATE, now)
                .where(TB_MAIL.MAIL_SEQ.eq(next))
                .returning()
                .fetchOptional(
                        r -> new PendingMail(r.getMailSeq(), lane, r.getPayload(), r.getAttempt(), r.getExpireDate()));
    }

    /** 끝낸다 — 내용(비밀값)은 이때 지운다 */
    public void finish(long mailSeq, MailStatus status, String failReason, Instant now) {
        dsl.update(TB_MAIL)
                .set(TB_MAIL.STATUS, status)
                .setNull(TB_MAIL.PAYLOAD)
                .set(TB_MAIL.FAIL_REASON, failReason)
                .set(TB_MAIL.UPDATE_DATE, now)
                .where(TB_MAIL.MAIL_SEQ.eq(mailSeq))
                .and(IS_PENDING)
                .execute();
    }

    /** 임대가 끝나 다른 일꾼이 다시 꺼냈으면(시도 횟수가 다르다) 건드리지 않는다 */
    public void scheduleRetry(PendingMail mail, String failReason, Instant retryAt, Instant now) {
        dsl.update(TB_MAIL)
                .set(TB_MAIL.NEXT_ATTEMPT_DATE, retryAt)
                .set(TB_MAIL.FAIL_REASON, failReason)
                .set(TB_MAIL.UPDATE_DATE, now)
                .where(TB_MAIL.MAIL_SEQ.eq(mail.mailSeq()))
                .and(TB_MAIL.ATTEMPT.eq(mail.attempt()))
                .and(IS_PENDING)
                .execute();
    }

    /**
     * 시각이 된 메일이 있는 갈래마다 하나씩 — 그 메일이 갈래를 깨우는 이벤트가 된다.
     * 아직 나가지 못한 이벤트가 있는 갈래는 뺀다 — 그 이벤트가 깨운다(Kafka 장애 동안 outbox 에 끝없이 쌓이지 않게).
     */
    public List<Long> findWaiting(Instant now) {
        var signaled = TB_MAIL.as("signaled");
        return dsl.select(min(TB_MAIL.MAIL_SEQ))
                .from(TB_MAIL)
                .where(IS_PENDING)
                .and(TB_MAIL.NEXT_ATTEMPT_DATE.le(now))
                .and(notExists(selectOne()
                        .from(TB_OUTBOX_EVENT)
                        .join(signaled)
                        .on(signaled.MAIL_SEQ.eq(TB_OUTBOX_EVENT.AGGREGATE_SEQ))
                        .where(TB_OUTBOX_EVENT.PUBLISHED_DATE.isNull())
                        .and(TB_OUTBOX_EVENT.AGGREGATE_TYPE.eq(AggregateType.MAIL))
                        .and(signaled.TENANT_SEQ.eq(TB_MAIL.TENANT_SEQ))
                        .and(signaled.MAIL_TYPE.eq(TB_MAIL.MAIL_TYPE))))
                .groupBy(TB_MAIL.TENANT_SEQ, TB_MAIL.MAIL_TYPE)
                .fetch(Record1::value1);
    }

    /** 만료된 지 오래된 행까지 상태와 상관없이 지운다 — 처리되지 못한 행의 암호문도 남기지 않는다 */
    public int deleteRegisteredBefore(Instant threshold, int limit) {
        var targets = dsl.select(TB_MAIL.MAIL_SEQ)
                .from(TB_MAIL)
                .where(TB_MAIL.REGISTER_DATE.lt(threshold))
                .limit(limit);
        return dsl.deleteFrom(TB_MAIL).where(TB_MAIL.MAIL_SEQ.in(targets)).execute();
    }

    /** 만료됐는데 끝나지 않은 메일(DLQ 로 빠짐 등)을 실패로 닫는다 */
    public int failExpired(String failReason, Instant now) {
        return dsl.update(TB_MAIL)
                .set(TB_MAIL.STATUS, MailStatus.FAILED)
                .setNull(TB_MAIL.PAYLOAD)
                .set(TB_MAIL.FAIL_REASON, failReason)
                .set(TB_MAIL.UPDATE_DATE, now)
                .where(IS_PENDING)
                .and(TB_MAIL.EXPIRE_DATE.lt(now))
                .execute();
    }

    public record NewMail(MailLane lane, String payload, Instant expireAt) {}

    public record PendingMail(long mailSeq, MailLane lane, String payload, int attempt, Instant expireAt) {}
}
