package com.thinkfree.drive.email.queue;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.thinkfree.drive.common.DriveFixtures;
import com.thinkfree.drive.common.DriveIntegrationTest;
import com.thinkfree.drive.email.exception.EmailSendException;
import com.thinkfree.drive.email.service.EmailService;
import com.thinkfree.drive.event.share.target.ShareTargetReplacedEvent;
import com.thinkfree.drive.event.user.UserCsvRegisteredEvent;
import com.thinkfree.drive.event.user.UserPasswordResetRequestedEvent;
import com.thinkfree.drive.global.exception.ApiRuntimeException;
import com.thinkfree.drive.global.service.ClientDomainService;
import com.thinkfree.drive.outbox.model.OutboxEvent;
import com.thinkfree.drive.outbox.service.OutboxAppender;
import com.thinkfree.drive.resource.enums.ResourceType;
import com.thinkfree.drive.smtpconfig.exception.SmtpConfigErrorCode;
import com.thinkfree.drive.user.enums.RoleType;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.kafka.KafkaContainer;

/** 메일·용량 경고 E2E — 도메인 이벤트 → tb_mail·outbox → relay → Kafka → 워커. SMTP 직전(EmailService)만 대역이다 */
@DriveIntegrationTest
class MailQueueIntegrationTest {

    private static final Duration WAIT = Duration.ofSeconds(30);
    private static final int TENANT = DriveFixtures.DEFAULT_TENANT;

    static final KafkaContainer KAFKA =
            new KafkaContainer(System.getProperty("drive.test.kafka.image", "apache/kafka:4.1.1"));

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        KAFKA.start();
        registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
        registry.add("spring.kafka.admin.auto-create", () -> "true");
        registry.add("drive.notification.worker.enabled", () -> "true");
        registry.add("drive.notification.topic.partitions", () -> "1");
        registry.add("drive.mail.max-attempts", () -> "3");
        registry.add("drive.mail.retry-interval", () -> "50ms");
        registry.add("drive.mail.requeue-interval", () -> "200ms");
        registry.add("drive.outbox.relay-interval", () -> "200ms");
    }

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    TransactionTemplate tx;

    @Autowired
    ApplicationEventPublisher publisher;

    @Autowired
    OutboxAppender outboxAppender;

    @Autowired
    MailRepository mailRepository;

    @Autowired
    MailDeliveryService deliveryService;

    @MockitoBean
    EmailService emailService;

    @MockitoBean
    ClientDomainService clientDomainService;

    @BeforeEach
    void setUp() {
        when(clientDomainService.getDomain(TENANT)).thenReturn("https://drive.example.com");
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM tb_mail");
        jdbc.update("DELETE FROM tb_outbox_event");
    }

    @Test
    void 재설정_메일을_보내고_토큰은_대기열_어디에도_평문으로_남지_않는다() {
        doThrow(new EmailSendException("down")).doNothing().when(emailService).sendPasswordResetEmail(any());

        publishInTransaction(resetEvent());
        assertThat(jdbc.queryForObject("SELECT payload FROM tb_mail", String.class))
                .isNotBlank()
                .doesNotContain("secret-token", "to@example.com");

        awaitStatus(MailStatus.SENT);
        verify(emailService, times(2))
                .sendPasswordResetEmail(argThat(dto -> dto.getToEmail().equals("to@example.com")
                        && dto.getResetLink().equals("https://drive.example.com/reset-password?t=secret-token")));
        assertThat(mail()).containsEntry("payload", null).containsEntry("attempt", 2);
        assertThat(jdbc.queryForList("SELECT payload::text FROM tb_outbox_event", String.class))
                .hasSize(2)
                .containsOnly("{}");
    }

    @Test
    void 롤백되면_메일도_없다() {
        tx.executeWithoutResult(s -> {
            publisher.publishEvent(resetEvent());
            s.setRollbackOnly();
        });

        assertThat(count("tb_mail")).isZero();
        assertThat(count("tb_outbox_event")).isZero();
    }

    @Test
    void 수신자마다_따로_보내_한_명이_실패해도_나머지는_한_번만_간다() {
        doThrow(new EmailSendException("mailbox unavailable"))
                .when(emailService)
                .sendShareTargetAddedEmail(
                        argThat(dto -> dto != null && dto.getRecipientEmails().contains("bad@example.com")));

        publishInTransaction(new ShareTargetReplacedEvent(
                TENANT,
                "me",
                "나",
                ResourceType.FILE,
                "a.txt",
                List.of("ok@example.com", "bad@example.com", "ok@example.com"),
                Locale.KOREAN));

        await().atMost(WAIT)
                .untilAsserted(() -> assertThat(
                                jdbc.queryForList("SELECT status FROM tb_mail ORDER BY mail_seq", String.class))
                        .containsExactly("SENT", "FAILED"));
        verify(emailService, times(1))
                .sendShareTargetAddedEmail(
                        argThat(dto -> dto.getRecipientEmails().equals(List.of("ok@example.com"))));
        verify(emailService, times(3))
                .sendShareTargetAddedEmail(
                        argThat(dto -> dto.getRecipientEmails().equals(List.of("bad@example.com"))));
        assertThat(jdbc.queryForList("SELECT fail_reason FROM tb_mail WHERE status = 'FAILED'", String.class))
                .containsExactly("EmailSendException");
        assertThat(jdbc.queryForObject("SELECT count(payload) FROM tb_mail", Long.class))
                .isZero();
    }

    @Test
    void SMTP_설정이_없으면_다시_시도하지_않는다() {
        doThrow(ApiRuntimeException.type(SmtpConfigErrorCode.SMTP_CONFIG_NOT_FOUND))
                .when(emailService)
                .sendUserCsvRegisteredEmail(anyInt(), any(), any());

        publishInTransaction(new UserCsvRegisteredEvent(
                Locale.KOREAN,
                List.of(new UserCsvRegisteredEvent.RegisteredUser("new@example.com", "initial-pw")),
                "Drive",
                TENANT));

        awaitStatus(MailStatus.FAILED);
        assertThat(mail()).containsEntry("attempt", 1).containsEntry("payload", null);
        assertThat(jdbc.queryForObject("SELECT event_type FROM tb_outbox_event", String.class))
                .isEqualTo("BULK_MAIL_REQUESTED");
    }

    @Test
    void 만료된_메일은_보내지_않고_내용을_지운다() {
        tx.executeWithoutResult(s -> publisher.publishEvent(resetEvent()));
        jdbc.update("UPDATE tb_mail SET expire_date = now() - interval '1 minute'");

        deliveryService.cleanUp();
        awaitStatus(MailStatus.FAILED);

        assertThat(mail()).containsEntry("payload", null).containsEntry("fail_reason", MailDeliveryService.EXPIRED);
    }

    @Test
    void 이미_보낸_메일의_이벤트가_다시_와도_또_보내지_않는다() {
        doNothing().when(emailService).sendPasswordResetEmail(any());
        publishInTransaction(resetEvent());
        awaitStatus(MailStatus.SENT);

        deliveryService.deliver(jdbc.queryForObject("SELECT mail_seq FROM tb_mail", Long.class));

        verify(emailService, after(500).times(1)).sendPasswordResetEmail(any());
        verify(emailService, never()).sendShareTargetAddedEmail(any());
    }

    @Test
    void 용량_이벤트는_지금_사용량으로_경고_단계를_남기고_중복이_와도_알림은_한_번이다() {
        int user = tx.execute(s -> DriveFixtures.of(jdbc).user(TENANT, RoleType.USER, "quota-queue"));
        try {
            jdbc.update("UPDATE tb_user SET use_quota_byte = 1000, total_quota_byte = 1000 WHERE user_seq = ?", user);

            tx.executeWithoutResult(s -> outboxAppender.appendAll(
                    List.of(OutboxEvent.quotaUsed(user, user), OutboxEvent.quotaUsed(user, user))));

            await().atMost(WAIT)
                    .untilAsserted(() -> assertThat(jdbc.queryForList(
                                    "SELECT last_threshold_percent FROM tb_user_quota_alert_state WHERE user_seq = ?",
                                    Integer.class,
                                    user))
                            .containsExactly(100));
            await().during(Duration.ofSeconds(1))
                    .atMost(WAIT)
                    .untilAsserted(() -> assertThat(jdbc.queryForObject(
                                    "SELECT count(*) FROM tb_notification WHERE user_seq = ?", Long.class, user))
                            .isEqualTo(1));
        } finally {
            tx.executeWithoutResult(s -> {
                var events = jdbc.queryForList(
                        "SELECT notification_event_seq FROM tb_notification WHERE user_seq = ?", Long.class, user);
                jdbc.update("DELETE FROM tb_notification WHERE user_seq = ?", user);
                events.forEach(
                        e -> jdbc.update("DELETE FROM tb_notification_event WHERE notification_event_seq = ?", e));
                for (String table : List.of("tb_user_quota_alert_state", "tb_user_role", "tb_user")) {
                    jdbc.update("DELETE FROM " + table + " WHERE user_seq = ?", user);
                }
            });
        }
    }

    private static UserPasswordResetRequestedEvent resetEvent() {
        return new UserPasswordResetRequestedEvent(
                "to@example.com", "사용자", "Drive", "secret-token", Locale.KOREAN, TENANT);
    }

    private void publishInTransaction(Object event) {
        tx.executeWithoutResult(s -> publisher.publishEvent(event));
    }

    private void awaitStatus(MailStatus status) {
        await().atMost(WAIT).untilAsserted(() -> assertThat(mail()).containsEntry("status", status.name()));
    }

    private Map<String, Object> mail() {
        return jdbc.queryForMap("SELECT * FROM tb_mail");
    }

    private long count(String table) {
        return jdbc.queryForObject("SELECT count(*) FROM " + table, Long.class);
    }
}
