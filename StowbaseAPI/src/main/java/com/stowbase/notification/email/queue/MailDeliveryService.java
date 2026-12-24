package com.stowbase.notification.email.queue;

import com.stowbase.common.outbox.model.OutboxEvent;
import com.stowbase.common.outbox.service.OutboxAppender;
import com.stowbase.notification.email.queue.MailRepository.PendingMail;
import com.stowbase.notification.email.util.SendTimeLimit;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.retry.support.RetryTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 메일 한 건의 상태 변화. SMTP 와 통신하는 동안 DB 트랜잭션을 잡지 않는다.
 * <p>
 * 꺼낼 때 다음 시도 시각을 임대 시간만큼 미뤄 두므로, 보내다 죽으면 그 시각에 다시 나간다(at-least-once).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MailDeliveryService {

    static final String EXPIRED = "EXPIRED";
    static final String ATTEMPTS_EXHAUSTED = "ATTEMPTS_EXHAUSTED";
    static final String SUPERSEDED = "SUPERSEDED";

    /** 발송 상한에 더해, 결과를 기록할 때까지의 여유 */
    private static final Duration LEASE_MARGIN = Duration.ofMinutes(2);

    private static final int PURGE_BATCH_SIZE = 5_000;

    /** 보낸 결과의 기록만 다시 한다 — 기록을 못 하면 이미 보낸 메일이 또 나간다 */
    private static final RetryTemplate RECORD_RETRY = RetryTemplate.builder()
            .maxAttempts(5)
            .exponentialBackoff(1_000, 2, 10_000)
            .build();

    private final MailRepository mailRepository;
    private final MailPayloadCipher cipher;
    private final MailDispatcher dispatcher;
    private final OutboxAppender outboxAppender;
    private final MailQueueProperty property;
    private final TransactionTemplate tx;
    private final MeterRegistry meterRegistry;

    Optional<MailLane> findLane(long mailSeq) {
        return mailRepository.findLane(mailSeq);
    }

    /** 지금 보낼 메일 하나를 꺼낸다 — 임대가 끝나기 전에는 다른 일꾼이 꺼내지 못한다 */
    Optional<PendingMail> claimNext(MailLane lane) {
        Instant now = Instant.now();
        Instant leaseUntil = now.plus(property.sendTimeout()).plus(LEASE_MARGIN);
        return tx.execute(s -> mailRepository.claimNext(lane, leaseUntil, now));
    }

    void deliver(PendingMail mail) {
        if (!mail.expireAt().isAfter(Instant.now())) {
            finish(mail, MailStatus.FAILED, EXPIRED);
            return;
        }
        if (mail.attempt() > property.maxAttempts()) { // 보내다 죽기를 되풀이한 메일
            finish(mail, MailStatus.FAILED, ATTEMPTS_EXHAUSTED);
            return;
        }
        try {
            MailMessage message = cipher.decrypt(mail.lane(), mail.payload());
            if (dispatcher.isStale(message)) {
                finish(mail, MailStatus.FAILED, SUPERSEDED);
                return;
            }
            SendTimeLimit.run(property.sendTimeout(), () -> dispatcher.dispatch(message));
        } catch (RuntimeException e) {
            onFailure(mail, MailFailure.of(e));
            return;
        }
        finish(mail, MailStatus.SENT, null);
    }

    /** 시각이 됐는데 아무도 꺼내지 않은 갈래(재시도·일꾼 중단·이벤트 유실)를 다시 깨운다 */
    public void wakeWaiting() {
        tx.executeWithoutResult(s -> outboxAppender.appendAll(mailRepository.findWaiting(Instant.now()).stream()
                .map(OutboxEvent::mailRequested)
                .toList()));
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

    private void onFailure(PendingMail mail, MailFailure failure) {
        Instant retryAt = Instant.now().plus(property.retryDelay(mail.attempt()));
        boolean giveUp =
                failure.permanent() || mail.attempt() >= property.maxAttempts() || !retryAt.isBefore(mail.expireAt());
        log.warn(
                "[Mail] {}: mailSeq={}, lane={}, attempt={}, reason={}",
                giveUp ? "giving up" : "failed, retry at " + retryAt,
                mail.mailSeq(),
                mail.lane(),
                mail.attempt(),
                failure.reason());
        if (giveUp) {
            finish(mail, MailStatus.FAILED, failure.reason());
            return;
        }
        record(() -> mailRepository.scheduleRetry(mail, failure.reason(), retryAt, Instant.now()));
        count(mail, "retry");
    }

    private void finish(PendingMail mail, MailStatus status, String reason) {
        record(() -> mailRepository.finish(mail.mailSeq(), status, reason, Instant.now()));
        count(mail, status.name().toLowerCase());
    }

    private void record(Runnable write) {
        RECORD_RETRY.execute(context -> {
            tx.executeWithoutResult(s -> write.run());
            return null;
        });
    }

    private void count(PendingMail mail, String result) {
        meterRegistry
                .counter("stowbase.mail.delivery", "type", mail.lane().type().name(), "result", result)
                .increment();
    }
}
