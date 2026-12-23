package com.thinkfree.drive.email.queue;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 메일 대기열 설정(drive.mail.*, docs/design/mail-queue.md).
 *
 * @param expiry        이 시간 안에 못 보내면 포기한다(재설정 메일은 링크 유효 시간이 더 짧으면 그쪽)
 * @param maxAttempts   발송 시도 상한
 * @param retryInterval 첫 재시도 간격 — 실패할 때마다 두 배
 * @param retention     끝난 행 보관 기간(내용은 끝날 때 이미 지운다)
 */
@ConfigurationProperties("drive.mail")
public record MailQueueProperty(
        @DefaultValue("24h") Duration expiry,
        @DefaultValue("6") int maxAttempts,
        @DefaultValue("1m") Duration retryInterval,
        @DefaultValue("30d") Duration retention) {

    /** @param attempt 방금 실패한 시도가 몇 번째인지(1부터) */
    Duration retryDelay(int attempt) {
        return retryInterval.multipliedBy(1L << Math.min(attempt - 1, 10));
    }
}
