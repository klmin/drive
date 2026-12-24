package com.stowbase.notification.email.queue;

import java.util.Arrays;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 메일 종류 — 내용의 형태를 정한다 */
@Getter
@RequiredArgsConstructor
public enum MailType {
    SHARE_TARGET_ADDED(MailMessage.ShareTargetAdded.class),
    PASSWORD_RESET(MailMessage.PasswordReset.class),
    /** CSV 일괄 등록 — 초기 비밀번호 */
    USER_REGISTERED(MailMessage.UserRegistered.class);

    private final Class<? extends MailMessage> messageType;

    public static MailType of(MailMessage message) {
        return Arrays.stream(values())
                .filter(type -> type.messageType.isInstance(message))
                .findFirst()
                .orElseThrow();
    }
}
