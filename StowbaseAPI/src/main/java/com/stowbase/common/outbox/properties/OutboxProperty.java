package com.stowbase.common.outbox.properties;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * outbox 설정(stowbase.outbox.*).
 *
 * @param relayInterval  relay 실행 간격(직전 실행이 끝난 뒤부터)
 * @param relayBatchSize 한 번에 읽어 발행하는 행 수
 * @param relayTimeBudget 한 번 실행에서 쓰는 최대 시간 — 적체가 있어도 ShedLock 을 오래 쥐지 않게 끊는다
 * @param publishTimeout 한 묶음 발행(브로커 ack)을 기다리는 최대 시간
 * @param retention      발행된 행 보관 기간 — 지나면 정리 배치가 지운다
 */
@ConfigurationProperties("stowbase.outbox")
public record OutboxProperty(
        @DefaultValue("1s") Duration relayInterval,
        @DefaultValue("500") int relayBatchSize,
        @DefaultValue("10s") Duration relayTimeBudget,
        @DefaultValue("30s") Duration publishTimeout,
        @DefaultValue("3d") Duration retention) {}
