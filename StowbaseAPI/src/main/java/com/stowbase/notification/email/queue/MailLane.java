package com.stowbase.notification.email.queue;

/** 발송 동시성을 나누는 단위 — 느린 테넌트가 다른 테넌트를, 일괄 등록이 재설정 메일을 막지 않게 한다 */
public record MailLane(int tenantSeq, MailType type) {

    static MailLane of(MailMessage message) {
        return new MailLane(message.tenantSeq(), MailType.of(message));
    }
}
