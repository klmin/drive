package com.thinkfree.drive.email.queue;

import com.thinkfree.drive.email.queue.MailRepository.PendingMail;
import com.thinkfree.drive.global.exception.ApiRuntimeException;
import com.thinkfree.drive.outbox.model.OutboxEvent;
import com.thinkfree.drive.outbox.service.OutboxAppender;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 메일 한 건 발송. SMTP 와 통신하는 동안 DB 트랜잭션을 잡지 않는다.
 * <p>
 * 발송 실패는 예외로 던지지 않고 재시도 시각을 적어 둔다 — 컨슈머가 그 자리에서 기다리면 SMTP 가 죽은 테넌트 하나가
 * 같은 파티션의 다른 테넌트 메일까지 막는다. 보낸 직후 기록 전에 죽으면 한 번 더 갈 수 있다(at-least-once).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MailDeliveryService {

    static final String EXPIRED = "EXPIRED";

    private static final int RETRY_BATCH_SIZE = 500;
    private static final int PURGE_BATCH_SIZE = 5_000;

    private final MailRepository mailRepository;
    private final MailPayloadCipher cipher;
    private final MailDispatcher dispatcher;
    private final OutboxAppender outboxAppender;
    private final MailQueueProperty property;
    private final TransactionTemplate tx;
    private final MeterRegistry meterRegistry;

    public void deliver(long mailSeq) {
        PendingMail mail = tx.execute(
                s -> mailRepository.startAttempt(mailSeq, Instant.now()).orElse(null));
        if (mail == null) {
            return;
        }
        if (!mail.expireAt().isAfter(Instant.now())) {
            finish(mail, MailStatus.FAILED, EXPIRED);
            return;
        }
        try {
            dispatcher.dispatch(cipher.decrypt(mail.tenantSeq(), mail.type(), mail.payload()));
        } catch (RuntimeException e) {
            onFailure(mail, e);
            return;
        }
        finish(mail, MailStatus.SENT, null);
    }

    /** 재시도 시각이 된 메일을 다시 대기열에 넣는다 */
    public int requeueDue() {
        Integer requeued = tx.execute(s -> {
            var due = mailRepository.takeDue(Instant.now(), RETRY_BATCH_SIZE);
            outboxAppender.appendAll(due.stream()
                    .map(m -> OutboxEvent.mailRequested(m.mailSeq(), m.type().getEventType()))
                    .toList());
            return due.size();
        });
        return requeued == null ? 0 : requeued;
    }

    /** 만료된 메일은 실패로 닫고(내용 삭제), 보관 기간이 지난 행은 지운다 */
    public void cleanUp() {
        Instant now = Instant.now();
        Integer expired = tx.execute(s -> mailRepository.failExpired(EXPIRED, now));
        if (expired != null && expired > 0) {
            log.warn("[Mail] expired before delivery: {}", expired);
        }
        Integer deleted;
        do {
            deleted = tx.execute(
                    s -> mailRepository.deleteRegisteredBefore(now.minus(property.retention()), PURGE_BATCH_SIZE));
        } while (deleted != null && deleted == PURGE_BATCH_SIZE);
    }

    private void onFailure(PendingMail mail, RuntimeException e) {
        String reason = reasonOf(e);
        Instant now = Instant.now();
        Instant retryAt = now.plus(property.retryDelay(mail.attempt()));
        if (isPermanent(e) || mail.attempt() >= property.maxAttempts() || !retryAt.isBefore(mail.expireAt())) {
            log.error(
                    "[Mail] giving up: mailSeq={}, tenant={}, type={}, attempt={}",
                    mail.mailSeq(),
                    mail.tenantSeq(),
                    mail.type(),
                    mail.attempt(),
                    e);
            finish(mail, MailStatus.FAILED, reason);
            return;
        }
        log.warn(
                "[Mail] failed, retry at {}: mailSeq={}, tenant={}, type={}, attempt={}",
                retryAt,
                mail.mailSeq(),
                mail.tenantSeq(),
                mail.type(),
                mail.attempt(),
                e);
        tx.executeWithoutResult(s -> mailRepository.scheduleRetry(mail.mailSeq(), reason, retryAt, now));
        count(mail.type(), "retry");
    }

    private void finish(PendingMail mail, MailStatus status, String reason) {
        tx.executeWithoutResult(s -> mailRepository.finish(mail.mailSeq(), status, reason, Instant.now()));
        count(mail.type(), status.name().toLowerCase());
    }

    private void count(MailType type, String result) {
        meterRegistry
                .counter("drive.mail.delivery", "type", type.name(), "result", result)
                .increment();
    }

    /** SMTP 미설정·풀 수 없는 내용처럼 다시 해도 같은 결과인 실패 */
    private static boolean isPermanent(RuntimeException e) {
        return e instanceof ApiRuntimeException || e instanceof IllegalArgumentException;
    }

    /** SMTP 오류 문구에는 수신자 주소가 섞일 수 있어 예외 종류만 남긴다 */
    private static String reasonOf(Throwable e) {
        if (e instanceof ApiRuntimeException api) {
            return api.getCode().getErrorCode();
        }
        Throwable root = e;
        while (root.getCause() != null) {
            root = root.getCause();
        }
        return root.getClass().getSimpleName();
    }
}
