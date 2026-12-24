package com.stowbase.notification.email.queue;

import java.time.Duration;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 메일 대기열 설정(stowbase.mail.*, docs/design/mail-queue.md).
 *
 * @param expiry        이 시간 안에 못 보내면 포기한다(재설정 메일은 링크 유효 시간이 더 짧으면 그쪽)
 * @param maxAttempts   발송 시도 상한 — 기본값이면 약 9~13시간에 걸쳐 시도한다
 * @param retryInterval 첫 재시도 간격 — 실패할 때마다 두 배에 흩뜨림을 더한다(한꺼번에 실패한 메일이 같은 시각에 몰리지 않게)
 * @param sendTimeout   한 건을 보내는 데 쓰는 전체 시간 상한 — 짧으면 본문을 받고 늦게 답하는 서버에 같은 메일이 거듭 간다
 * @param laneConcurrency 테넌트·메일 종류마다 동시에 보내는 수(WAS 당)
 * @param retention     끝난 행 보관 기간(내용은 끝날 때 이미 지운다)
 */
@ConfigurationProperties("stowbase.mail")
public record MailQueueProperty(
        @DefaultValue("24h") Duration expiry,
        @DefaultValue("10") int maxAttempts,
        @DefaultValue("1m") Duration retryInterval,
        @DefaultValue("3m") Duration sendTimeout,
        @DefaultValue("2") int laneConcurrency,
        @DefaultValue("30d") Duration retention) {

    /** @param attempt 방금 실패한 시도가 몇 번째인지(1부터) */
    Duration retryDelay(int attempt) {
        Duration base = retryInterval.multipliedBy(1L << Math.min(attempt - 1, 10));
        return base.plusMillis(ThreadLocalRandom.current().nextLong(base.toMillis() / 2 + 1));
    }
}
