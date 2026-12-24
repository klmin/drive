package com.stowbase.notification.email.queue;

import com.stowbase.drive.share.event.target.ShareTargetReplacedEvent;
import com.stowbase.identity.user.event.UserCsvRegisteredEvent;
import com.stowbase.identity.user.event.UserPasswordResetRequestedEvent;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** 메일을 부르는 도메인 이벤트 → 대기열. 발행한 쪽 트랜잭션 안에서 바로 넣는다(커밋 뒤 비동기로 넣으면 그 사이에 잃는다) */
@Component
@RequiredArgsConstructor
public class MailEnqueueListener {

    private final MailQueue mailQueue;

    @EventListener
    public void on(ShareTargetReplacedEvent event) {
        mailQueue.enqueue(event.shareTargetUserEmails().stream()
                .distinct()
                .map(email -> new MailMessage.ShareTargetAdded(
                        event.tenantSeq(),
                        event.locale(),
                        email,
                        event.requestUserId(),
                        event.requestUserName(),
                        event.resourceType(),
                        event.resourceName()))
                .toList());
    }

    @EventListener
    public void on(UserPasswordResetRequestedEvent event) {
        mailQueue.enqueue(List.of(new MailMessage.PasswordReset(
                event.tenantSeq(),
                event.locale(),
                event.toEmail(),
                event.userName(),
                event.serviceName(),
                event.token())));
    }

    @EventListener
    public void on(UserCsvRegisteredEvent event) {
        mailQueue.enqueue(event.users().stream()
                .map(user -> new MailMessage.UserRegistered(
                        event.tenantSeq(), event.locale(), user.userEmail(), event.serviceName(), user.pw()))
                .toList());
    }
}
