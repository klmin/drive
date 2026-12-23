package com.thinkfree.drive.email.queue;

import com.thinkfree.drive.email.queue.MailRepository.NewMail;
import com.thinkfree.drive.outbox.model.OutboxEvent;
import com.thinkfree.drive.outbox.service.OutboxAppender;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 메일을 부른 변경과 같은 트랜잭션에 보낼 메일을 넣는다 — 커밋되면 반드시 발송을 시도하고, 롤백되면 메일도 없다.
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
        List<NewMail> mails = new ArrayList<>(messages.size());
        for (MailMessage m : messages) {
            mails.add(new NewMail(m.tenantSeq(), MailType.of(m), cipher.encrypt(m), now.plus(expiryOf(m))));
        }
        List<Long> seqs = mailRepository.insertAll(mails, now);
        outboxAppender.appendAll(IntStream.range(0, mails.size())
                .mapToObj(i -> OutboxEvent.mailRequested(
                        seqs.get(i), mails.get(i).type().getEventType()))
                .toList());
    }

    /** 링크가 만료된 뒤의 재설정 메일은 보내지 않는다 */
    private Duration expiryOf(MailMessage message) {
        return message instanceof MailMessage.PasswordReset && passwordResetExpiry.compareTo(property.expiry()) < 0
                ? passwordResetExpiry
                : property.expiry();
    }
}
