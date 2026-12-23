package com.thinkfree.drive.email.queue;

import static com.thinkfree.drive.jooq.Tables.TB_MAIL;

import com.thinkfree.drive.global.jooq.JooqBatches;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.jooq.DSLContext;
import org.springframework.stereotype.Repository;

/** tb_mail — 전역 대기열이라 테넌트 조건이 없다. 행이 tenant_seq 를 싣고 워커가 그 테넌트의 SMTP 로만 보낸다 */
@Repository
@RequiredArgsConstructor
public class MailRepository {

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
                    TB_MAIL.EXPIRE_DATE,
                    TB_MAIL.REGISTER_DATE,
                    TB_MAIL.UPDATE_DATE);
            for (NewMail m : mails.subList(from, Math.min(from + JooqBatches.CHUNK_SIZE, mails.size()))) {
                insert =
                        insert.values(m.tenantSeq(), m.type(), m.payload(), MailStatus.PENDING, m.expireAt(), now, now);
            }
            seqs.addAll(insert.returning(TB_MAIL.MAIL_SEQ).fetch(TB_MAIL.MAIL_SEQ));
        }
        return seqs;
    }

    /** 지금 보낼 메일이면 시도 횟수를 올리고 꺼낸다. 이미 끝났거나 재시도 시각을 기다리는 중이면 없다(중복 전달) */
    public Optional<PendingMail> startAttempt(long mailSeq, Instant now) {
        return dsl.update(TB_MAIL)
                .set(TB_MAIL.ATTEMPT, TB_MAIL.ATTEMPT.plus(1))
                .set(TB_MAIL.UPDATE_DATE, now)
                .where(TB_MAIL.MAIL_SEQ.eq(mailSeq))
                .and(TB_MAIL.STATUS.eq(MailStatus.PENDING))
                .and(TB_MAIL.RETRY_DATE.isNull())
                .returning()
                .fetchOptional(r -> new PendingMail(
                        r.getMailSeq(),
                        r.getTenantSeq(),
                        r.getMailType(),
                        r.getPayload(),
                        r.getAttempt(),
                        r.getExpireDate()));
    }

    /** 끝낸다 — 내용(비밀값)은 이때 지운다 */
    public void finish(long mailSeq, MailStatus status, String failReason, Instant now) {
        dsl.update(TB_MAIL)
                .set(TB_MAIL.STATUS, status)
                .setNull(TB_MAIL.PAYLOAD)
                .setNull(TB_MAIL.RETRY_DATE)
                .set(TB_MAIL.FAIL_REASON, failReason)
                .set(TB_MAIL.UPDATE_DATE, now)
                .where(TB_MAIL.MAIL_SEQ.eq(mailSeq))
                .and(TB_MAIL.STATUS.eq(MailStatus.PENDING))
                .execute();
    }

    public void scheduleRetry(long mailSeq, String failReason, Instant retryAt, Instant now) {
        dsl.update(TB_MAIL)
                .set(TB_MAIL.RETRY_DATE, retryAt)
                .set(TB_MAIL.FAIL_REASON, failReason)
                .set(TB_MAIL.UPDATE_DATE, now)
                .where(TB_MAIL.MAIL_SEQ.eq(mailSeq))
                .and(TB_MAIL.STATUS.eq(MailStatus.PENDING))
                .execute();
    }

    /** 재시도 시각이 된 메일을 꺼내 대기 표시를 지운다 — 같은 트랜잭션에서 outbox 에 넣어야 한다 */
    public List<DueMail> takeDue(Instant now, int limit) {
        var due = dsl.select(TB_MAIL.MAIL_SEQ)
                .from(TB_MAIL)
                .where(TB_MAIL.RETRY_DATE.le(now))
                .orderBy(TB_MAIL.RETRY_DATE)
                .limit(limit)
                .forUpdate()
                .skipLocked();
        return dsl.update(TB_MAIL)
                .setNull(TB_MAIL.RETRY_DATE)
                .where(TB_MAIL.MAIL_SEQ.in(due))
                .returning(TB_MAIL.MAIL_SEQ, TB_MAIL.MAIL_TYPE)
                .fetch(r -> new DueMail(r.getMailSeq(), r.getMailType()));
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
                .setNull(TB_MAIL.RETRY_DATE)
                .set(TB_MAIL.FAIL_REASON, failReason)
                .set(TB_MAIL.UPDATE_DATE, now)
                .where(TB_MAIL.STATUS.eq(MailStatus.PENDING))
                .and(TB_MAIL.EXPIRE_DATE.lt(now))
                .execute();
    }

    public record NewMail(int tenantSeq, MailType type, String payload, Instant expireAt) {}

    public record PendingMail(
            long mailSeq, int tenantSeq, MailType type, String payload, int attempt, Instant expireAt) {}

    public record DueMail(long mailSeq, MailType type) {}
}
