package com.stowbase.notification.email.queue;

public enum MailStatus {
    PENDING,
    SENT,
    /** 다시 보내지 않는다 — 시도 횟수 초과·만료·SMTP 미설정 */
    FAILED
}
