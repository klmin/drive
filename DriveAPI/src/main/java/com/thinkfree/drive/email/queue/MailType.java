package com.thinkfree.drive.email.queue;

import com.thinkfree.drive.outbox.model.OutboxEventType;
import java.util.Arrays;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 메일 종류 — 내용의 형태와 나갈 토픽을 함께 정한다 */
@Getter
@RequiredArgsConstructor
public enum MailType {
    SHARE_TARGET_ADDED(MailMessage.ShareTargetAdded.class, OutboxEventType.MAIL_REQUESTED),
    PASSWORD_RESET(MailMessage.PasswordReset.class, OutboxEventType.MAIL_REQUESTED),
    /** CSV 일괄 등록 — 한 번에 수천 건이라 다른 메일을 막지 않게 토픽을 나눈다 */
    USER_REGISTERED(MailMessage.UserRegistered.class, OutboxEventType.BULK_MAIL_REQUESTED);

    private final Class<? extends MailMessage> messageType;
    private final OutboxEventType eventType;

    public static MailType of(MailMessage message) {
        return Arrays.stream(values())
                .filter(type -> type.messageType.isInstance(message))
                .findFirst()
                .orElseThrow();
    }
}
