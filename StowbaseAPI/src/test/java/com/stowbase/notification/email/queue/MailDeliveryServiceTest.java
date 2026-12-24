package com.stowbase.notification.email.queue;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.stowbase.common.outbox.service.OutboxAppender;
import com.stowbase.notification.email.queue.MailRepository.PendingMail;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

class MailDeliveryServiceTest {

    private final MailRepository repository = mock(MailRepository.class);
    private final MailDispatcher dispatcher = mock(MailDispatcher.class);
    private final MailDeliveryService service = new MailDeliveryService(
            repository,
            mock(MailPayloadCipher.class),
            dispatcher,
            mock(OutboxAppender.class),
            new MailQueueProperty(
                    Duration.ofHours(1), 3, Duration.ofMinutes(1), Duration.ofMinutes(1), 1, Duration.ofDays(1)),
            new TransactionTemplate(mock(PlatformTransactionManager.class)),
            new SimpleMeterRegistry());

    @Test
    void 보낸_뒤_기록이_실패하면_발송이_아니라_기록만_다시_한다() {
        doThrow(new DataAccessResourceFailureException("db down"))
                .doNothing()
                .when(repository)
                .finish(anyLong(), any(), any(), any());

        service.deliver(new PendingMail(
                7,
                new MailLane(1, MailType.PASSWORD_RESET),
                "payload",
                1,
                Instant.now().plusSeconds(600)));

        verify(dispatcher, times(1)).dispatch(any());
        verify(repository, times(2)).finish(eq(7L), eq(MailStatus.SENT), any(), any());
    }
}
