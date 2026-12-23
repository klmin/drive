package com.stowbase.notification.email.queue;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.stowbase.notification.email.queue.MailRepository.PendingMail;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class MailWorkerTest {

    private static final MailLane SLOW = new MailLane(1, MailType.SHARE_TARGET_ADDED);
    private static final MailLane OTHER = new MailLane(2, MailType.PASSWORD_RESET);
    private static final int LANE_CONCURRENCY = 2;

    private final MailDeliveryService delivery = mock(MailDeliveryService.class);
    private final MailWorker worker = new MailWorker(
            delivery,
            new MailQueueProperty(
                    Duration.ofHours(1),
                    3,
                    Duration.ofMinutes(1),
                    Duration.ofMinutes(1),
                    LANE_CONCURRENCY,
                    Duration.ofDays(1)));
    private final CountDownLatch slowServer = new CountDownLatch(1);

    @AfterEach
    void close() throws InterruptedException {
        slowServer.countDown();
        worker.close();
    }

    @Test
    void 답하지_않는_테넌트는_자기_몫만_쓰고_다른_테넌트의_메일은_바로_나간다() {
        Queue<PendingMail> slow = queue(SLOW, 50);
        Queue<PendingMail> other = queue(OTHER, 10);
        AtomicInteger sending = new AtomicInteger();
        AtomicInteger sent = new AtomicInteger();
        doAnswer(call -> {
                    if (call.<PendingMail>getArgument(0).lane().equals(SLOW)) {
                        sending.incrementAndGet();
                        slowServer.await();
                    } else {
                        sent.incrementAndGet();
                    }
                    return null;
                })
                .when(delivery)
                .deliver(any());

        for (int i = 0; i < 20; i++) {
            worker.wake(SLOW);
        }
        worker.wake(OTHER);

        await().untilAsserted(() -> assertThat(sent).hasValue(10));
        assertThat(other).isEmpty();
        await().untilAsserted(() -> assertThat(sending).hasValue(LANE_CONCURRENCY));
        assertThat(slow).hasSize(50 - LANE_CONCURRENCY);
    }

    @Test
    void 한_번만_깨워도_남은_메일을_모두_보낸다() {
        AtomicInteger sent = new AtomicInteger();
        doAnswer(call -> sent.incrementAndGet()).when(delivery).deliver(any());
        queue(OTHER, 30);

        worker.wake(OTHER);

        await().untilAsserted(() -> assertThat(sent).hasValue(30));
    }

    @Test
    void 다_보내면_자리를_돌려줘_다음_메일도_나간다() {
        AtomicInteger sent = new AtomicInteger();
        doAnswer(call -> sent.incrementAndGet()).when(delivery).deliver(any());

        for (int round = 1; round <= 3; round++) {
            queue(OTHER, 30);
            int expected = round * 30;
            await().untilAsserted(() -> {
                worker.wake(OTHER);
                assertThat(sent).hasValue(expected);
            });
        }
    }

    private Queue<PendingMail> queue(MailLane lane, int count) {
        Queue<PendingMail> mails = new ConcurrentLinkedQueue<>();
        for (int i = 0; i < count; i++) {
            mails.add(new PendingMail(i, lane, "payload", 1, Instant.MAX));
        }
        when(delivery.claimNext(lane)).thenAnswer(call -> Optional.ofNullable(mails.poll()));
        return mails;
    }
}
