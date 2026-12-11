package com.thinkfree.drive.outbox.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

/**
 * outbox 설정(drive.outbox.*). 쓰는 기능(문서 AI)이 켜져 있을 때만 쌓는다 — application.yml 에서 enabled 를 drive.document.enabled 에 묶는다.
 *
 * @param enabled        false 면 append 가 아무것도 쓰지 않고 relay 빈도 없다
 * @param relayInterval  relay 실행 간격(직전 실행이 끝난 뒤부터)
 * @param relayBatchSize 한 번에 읽어 발행하는 행 수
 * @param relayTimeBudget 한 번 실행에서 쓰는 최대 시간 — 적체가 있어도 ShedLock 을 오래 쥐지 않게 끊는다
 * @param publishTimeout 한 묶음 발행(브로커 ack)을 기다리는 최대 시간
 * @param retention      발행된 행 보관 기간 — 지나면 정리 배치가 지운다
 */
@ConfigurationProperties("drive.outbox")
public record OutboxProperty(
        @DefaultValue("false") boolean enabled,
        @DefaultValue("1s") Duration relayInterval,
        @DefaultValue("500") int relayBatchSize,
        @DefaultValue("10s") Duration relayTimeBudget,
        @DefaultValue("30s") Duration publishTimeout,
        @DefaultValue("3d") Duration retention
) {
}
