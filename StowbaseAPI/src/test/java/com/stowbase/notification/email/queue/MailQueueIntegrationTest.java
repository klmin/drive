package com.stowbase.notification.email.queue;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.stowbase.common.StowbaseFixtures;
import com.stowbase.common.StowbaseIntegrationTest;
import com.stowbase.common.TestKafkaContainer;
import com.stowbase.common.exception.ApiRuntimeException;
import com.stowbase.common.outbox.model.OutboxEvent;
import com.stowbase.common.outbox.service.OutboxAppender;
import com.stowbase.identity.auth.utils.TokenHasher;
import com.stowbase.identity.tenant.domain.ClientDomainService;
import com.stowbase.identity.user.enums.RoleType;
import com.stowbase.identity.user.event.UserCsvRegisteredEvent;
import com.stowbase.identity.user.event.UserPasswordResetRequestedEvent;
import com.stowbase.identity.user.token.entity.PasswordResetToken;
import com.stowbase.identity.user.token.repository.PasswordResetTokenRepository;
import com.stowbase.notification.email.event.ShareTargetReplacedEvent;
import com.stowbase.notification.email.exception.EmailSendException;
import com.stowbase.notification.email.queue.MailRepository.PendingMail;
import com.stowbase.notification.email.service.EmailService;
import com.stowbase.notification.resource.NotificationResourceType;
import com.stowbase.notification.smtpconfig.exception.SmtpConfigErrorCode;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.kafka.KafkaContainer;

/** 메일·용량 경고 E2E — 도메인 이벤트 → tb_mail·outbox → relay → Kafka → 워커. SMTP 직전(EmailService)만 대역이다 */
@StowbaseIntegrationTest
class MailQueueIntegrationTest {

    private static final Duration WAIT = Duration.ofSeconds(30);
    private static final int TENANT = StowbaseFixtures.DEFAULT_TENANT;
    private static final Duration LEASE = Duration.ofMinutes(3);
    private static final String TOKEN = "secret-token";

    static final KafkaContainer KAFKA = TestKafkaContainer.create();

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        KAFKA.start();
        registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
        registry.add("spring.kafka.admin.auto-create", () -> "true");
        registry.add("stowbase.notification.worker.enabled", () -> "true");
        registry.add("stowbase.notification.topic.partitions", () -> "1");
        registry.add("stowbase.mail.max-attempts", () -> "3");
        registry.add("stowbase.mail.retry-interval", () -> "50ms");
        registry.add("stowbase.mail.wake-interval", () -> "200ms");
        registry.add("stowbase.outbox.relay-interval", () -> "200ms");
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

    @Autowired
    MailQueue mailQueue;

    @Autowired
    MailPayloadCipher cipher;

    @Autowired
    PasswordResetTokenRepository resetTokens;

    @MockitoBean
    EmailService emailService;

    @MockitoBean
    ClientDomainService clientDomainService;

    @BeforeEach
    void setUp() {
        when(clientDomainService.getDomain(TENANT)).thenReturn("https://stowbase.example.com");
        issueResetToken();
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM tb_mail");
        jdbc.update("DELETE FROM tb_outbox_event");
        resetTokens.deleteByTokenHash(TokenHasher.hash(TOKEN));
    }

    @Test
    void 재설정_메일을_보내고_토큰은_대기열_어디에도_평문으로_남지_않는다() {
        doThrow(new EmailSendException("down")).doNothing().when(emailService).sendPasswordResetEmail(any());

        publishInTransaction(resetEvent());
        assertThat(jdbc.queryForObject("SELECT payload FROM tb_mail", String.class))
                .isNotBlank()
                .doesNotContain(TOKEN, "to@example.com");

        awaitStatus(MailStatus.SENT);
        verify(emailService, times(2))
                .sendPasswordResetEmail(argThat(dto -> dto.getToEmail().equals("to@example.com")
                        && dto.getResetLink().equals("https://stowbase.example.com/reset-password?t=secret-token")));
        assertThat(mail()).containsEntry("payload", null).containsEntry("attempt", 2);
        assertThat(jdbc.queryForList("SELECT payload::text FROM tb_outbox_event", String.class))
                .isNotEmpty()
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
                NotificationResourceType.FILE,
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
                "Stowbase",
                TENANT));

        awaitStatus(MailStatus.FAILED);
        assertThat(mail()).containsEntry("attempt", 1).containsEntry("payload", null);
    }

    @Test
    void 다시_요청해_토큰이_사라진_재설정_메일은_보내지_않는다() {
        resetTokens.deleteByTokenHash(TokenHasher.hash(TOKEN));

        publishInTransaction(resetEvent());

        awaitStatus(MailStatus.FAILED);
        assertThat(mail()).containsEntry("payload", null).containsEntry("fail_reason", MailDeliveryService.SUPERSEDED);
        verify(emailService, never()).sendPasswordResetEmail(any());
    }

    @Test
    void 이벤트를_잃어도_스케줄러가_남은_메일을_보낸다() {
        insert(resetMessage(), Instant.now(), Instant.now().plusSeconds(3600));

        awaitStatus(MailStatus.SENT);
    }

    @Test
    void 나가지_못한_이벤트는_자기_갈래만_건너뛰게_하고_다른_갈래의_재시도는_막지_않는다() {
        tx.executeWithoutResult(
                s -> { // 커밋하지 않아 릴레이와 워커는 보지 못한다
                    Instant now = Instant.now();
                    var reset = resetMessage();
                    var otherTenant = new MailMessage.PasswordReset(
                            TENANT + 1, Locale.KOREAN, "other@example.com", "사용자", "Stowbase", TOKEN);
                    List<Long> seqs = mailRepository.insertAll(
                            List.of(newMail(reset, now.plusSeconds(3600)), newMail(otherTenant, now.plusSeconds(3600))),
                            now);
                    outboxAppender.append(OutboxEvent.mailRequested(seqs.getFirst()));

                    assertThat(mailRepository.findWaiting(now)).containsExactly(seqs.getLast());
                    s.setRollbackOnly();
                });
    }

    @Test
    void 꺼낸_메일은_임대가_끝날_때까지_다시_꺼내지_않는다() {
        MailLane lane = MailLane.of(resetMessage());
        Instant later = Instant.now().plus(Duration.ofHours(2)); // 도는 중인 워커가 집지 않게 미래 시각으로
        insert(resetMessage(), later, later.plusSeconds(3600));

        assertThat(claim(lane, later.minusSeconds(1))).isEmpty();
        assertThat(claim(lane, later)).get().returns(1, PendingMail::attempt);
        assertThat(claim(lane, later.plus(LEASE).minusSeconds(1))).isEmpty();
        assertThat(claim(lane, later.plus(LEASE))).get().returns(2, PendingMail::attempt);
    }

    @Test
    void 임대가_끝나_다시_꺼낸_메일은_앞선_일꾼의_실패_기록이_건드리지_않는다() {
        MailLane lane = MailLane.of(resetMessage());
        Instant later = Instant.now().plus(Duration.ofHours(2));
        insert(resetMessage(), later, later.plusSeconds(3600));
        PendingMail first = claim(lane, later).orElseThrow();
        claim(lane, later.plus(LEASE)).orElseThrow();
        Object leased = mail().get("next_attempt_date");

        tx.executeWithoutResult(s -> mailRepository.scheduleRetry(first, "late", later, later));

        assertThat(mail())
                .containsEntry("next_attempt_date", leased)
                .containsEntry("fail_reason", null)
                .containsEntry("attempt", 2);
    }

    @Test
    void 만료된_메일은_워커가_꺼내도_보내지_않고_내용을_지운다() {
        insert(resetMessage(), Instant.now(), Instant.now().minusSeconds(1));

        awaitStatus(MailStatus.FAILED);
        assertThat(mail()).containsEntry("payload", null).containsEntry("fail_reason", MailDeliveryService.EXPIRED);
        verify(emailService, never()).sendPasswordResetEmail(any());
    }

    @Test
    void 아무도_꺼내지_않은_만료_메일은_정리가_닫는다() {
        insert(resetMessage(), Instant.now().plusSeconds(3600), Instant.now().minusSeconds(1));

        deliveryService.cleanUp();

        assertThat(mail())
                .containsEntry("status", "FAILED")
                .containsEntry("payload", null)
                .containsEntry("fail_reason", MailDeliveryService.EXPIRED);
    }

    @Test
    void 이미_보낸_메일의_이벤트가_다시_와도_또_보내지_않는다() {
        publishInTransaction(resetEvent());
        awaitStatus(MailStatus.SENT);

        long mailSeq = jdbc.queryForObject("SELECT mail_seq FROM tb_mail", Long.class);
        tx.executeWithoutResult(s -> outboxAppender.append(OutboxEvent.mailRequested(mailSeq)));

        verify(emailService, after(1000).times(1)).sendPasswordResetEmail(any());
    }

    @Test
    void 한_번에_많이_넣어도_이벤트는_하나고_모두_한_번씩_나간다() {
        var users = IntStream.range(0, 1_100)
                .mapToObj(i -> new UserCsvRegisteredEvent.RegisteredUser("u" + i + "@example.com", "pw"))
                .toList();

        publishInTransaction(new UserCsvRegisteredEvent(Locale.KOREAN, users, "Stowbase", TENANT));

        await().atMost(WAIT)
                .untilAsserted(
                        () -> assertThat(count("tb_mail WHERE status = 'SENT'")).isEqualTo(1_100));
        verify(emailService, times(1_100)).sendUserCsvRegisteredEmail(anyInt(), any(), any());
    }

    @Test
    void 트랜잭션_밖에서는_넣지_못한다() {
        assertThatThrownBy(() -> mailQueue.enqueue(List.of(resetMessage())))
                .isInstanceOf(IllegalTransactionStateException.class);
    }

    @Test
    void 용량_이벤트는_지금_사용량으로_경고_단계를_남기고_중복이_와도_알림은_한_번이다() {
        int user = tx.execute(s -> StowbaseFixtures.of(jdbc).user(TENANT, RoleType.USER, "quota-queue"));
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
        return new UserPasswordResetRequestedEvent("to@example.com", "사용자", "Stowbase", TOKEN, Locale.KOREAN, TENANT);
    }

    private static MailMessage resetMessage() {
        return new MailMessage.PasswordReset(TENANT, Locale.KOREAN, "to@example.com", "사용자", "Stowbase", TOKEN);
    }

    private void issueResetToken() {
        Instant now = Instant.now();
        resetTokens.save(
                PasswordResetToken.of(StowbaseFixtures.ADMIN, TokenHasher.hash(TOKEN), now, now.plusSeconds(3600)));
    }

    /** 깨우는 이벤트 없이 행만 */
    private void insert(MailMessage message, Instant availableAt, Instant expireAt) {
        tx.executeWithoutResult(s -> mailRepository.insertAll(List.of(newMail(message, expireAt)), availableAt));
    }

    private MailRepository.NewMail newMail(MailMessage message, Instant expireAt) {
        return new MailRepository.NewMail(MailLane.of(message), cipher.encrypt(message), expireAt);
    }

    private Optional<PendingMail> claim(MailLane lane, Instant now) {
        return tx.execute(s -> mailRepository.claimNext(lane, now.plus(LEASE), now));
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
