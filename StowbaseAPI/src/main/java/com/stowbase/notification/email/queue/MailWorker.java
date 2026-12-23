package com.stowbase.notification.email.queue;

import jakarta.annotation.PreDestroy;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 메일을 꺼내 보내는 일꾼 — 깨우면 그 갈래(테넌트·종류)에 보낼 것이 없을 때까지 꺼낸다.
 * <p>
 * Kafka 컨슈머 스레드에서는 보내지 않는다: SMTP 가 느린 테넌트 하나가 컨슈머를 붙잡으면 다른 테넌트의 재설정 메일까지 만료된다.
 * 갈래마다 동시 발송 수를 따로 세므로 느린 갈래는 자기 몫만 쓴다. 꺼낸 뒤 WAS 가 죽어도 행이 남아 있어 다시 보낸다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MailWorker {

    private static final int SHUTDOWN_WAIT_SECONDS = 10;

    private final MailDeliveryService deliveryService;
    private final MailQueueProperty property;

    private final Map<MailLane, Integer> running = new ConcurrentHashMap<>();
    private final ExecutorService executor = Executors.newThreadPerTaskExecutor(
            Thread.ofVirtual().name("mail-worker-", 0).factory());

    /** 이 메일이 속한 갈래를 깨운다 */
    public void wake(long mailSeq) {
        deliveryService.findLane(mailSeq).ifPresent(this::wake);
    }

    void wake(MailLane lane) {
        if (executor.isShutdown() || !acquire(lane)) {
            return; // 자리가 없으면 일하는 쪽이 이어서 꺼낸다
        }
        try {
            executor.execute(() -> drain(lane));
        } catch (RuntimeException e) {
            release(lane);
            throw e;
        }
    }

    private void drain(MailLane lane) {
        try {
            while (!executor.isShutdown()) {
                var mail = deliveryService.claimNext(lane);
                if (mail.isEmpty()) {
                    return;
                }
                wake(lane); // 더 있을 수 있다 — 상한까지 하나씩 늘린다
                deliveryService.deliver(mail.get());
            }
        } catch (RuntimeException e) {
            log.warn("[Mail] worker stopped, scheduler will resume: lane={}", lane, e);
        } finally {
            release(lane);
        }
    }

    private boolean acquire(MailLane lane) {
        boolean[] acquired = {false};
        running.compute(lane, (key, count) -> {
            int current = count == null ? 0 : count;
            acquired[0] = current < property.laneConcurrency();
            return acquired[0] ? Integer.valueOf(current + 1) : count;
        });
        return acquired[0];
    }

    private void release(MailLane lane) {
        running.computeIfPresent(lane, (key, count) -> count == 1 ? null : count - 1);
    }

    @PreDestroy
    void close() throws InterruptedException {
        executor.shutdown();
        if (!executor.awaitTermination(SHUTDOWN_WAIT_SECONDS, TimeUnit.SECONDS)) {
            executor.shutdownNow();
        }
    }
}
