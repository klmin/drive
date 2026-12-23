package com.stowbase.notification.email.queue;

import com.stowbase.common.outbox.model.OutboxEvent;
import com.stowbase.common.outbox.service.OutboxAppender;
import com.stowbase.notification.email.queue.MailRepository.NewMail;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 메일을 부른 변경과 같은 트랜잭션에 보낼 메일을 넣는다 — 커밋되면 만료 전까지 발송을 시도하고, 롤백되면 메일도 없다.
 * 내용은 암호화해 tb_mail 에만 두고 outbox·Kafka 에는 mail_seq 만 싣는다.
 */
@Component
@RequiredArgsConstructor
public class MailQueue {

    private final MailRepository mailRepository;
    private final OutboxAppender outboxAppender;
    private final MailPayloadCipher cipher;
    private final MailQueueProperty property;

    @Value("${auth.token.password-reset-expiry}")
    private Duration passwordResetExpiry;

    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueue(List<? extends MailMessage> messages) {
        if (messages.isEmpty()) {
            return;
        }
        Instant now = Instant.now();
        List<NewMail> mails = messages.stream()
                .map(m -> new NewMail(MailLane.of(m), cipher.encrypt(m), now.plus(expiryOf(m))))
                .toList();
        List<Long> seqs = mailRepository.insertAll(mails, now);
        // 이벤트는 갈래를 깨우는 신호라 갈래마다 하나면 된다
        Map<MailLane, Long> wakeUps = new LinkedHashMap<>();
        for (int i = 0; i < mails.size(); i++) {
            wakeUps.putIfAbsent(mails.get(i).lane(), seqs.get(i));
        }
        outboxAppender.appendAll(
                wakeUps.values().stream().map(OutboxEvent::mailRequested).toList());
    }

    /** 링크가 만료된 뒤의 재설정 메일은 보내지 않는다 */
    private Duration expiryOf(MailMessage message) {
        return message instanceof MailMessage.PasswordReset && passwordResetExpiry.compareTo(property.expiry()) < 0
                ? passwordResetExpiry
                : property.expiry();
    }
}
