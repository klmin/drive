package com.stowbase.notification.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** 메일·용량 경고 워커 설정(stowbase.notification.*, docs/design/mail-queue.md) */
@ConfigurationProperties("stowbase.notification")
public record NotificationWorkerProperty(
        @DefaultValue Worker worker,
        @DefaultValue Topic topic,
        @DefaultValue Retry retry) {

    /**
     * @param enabled     워커(컨슈머) — 같은 이미지로 워커를 따로 띄울 때 WAS 는 false
     * @param concurrency 토픽마다 동시 처리 수(WAS 당)
     */
    public record Worker(
            @DefaultValue("true") boolean enabled,
            @DefaultValue("3") int concurrency) {}

    public record Topic(
            @DefaultValue("6") int partitions,
            @DefaultValue("1") short replicas) {}

    /** 처리 자체를 못 한 이벤트(DB 장애 등)의 재시도 — 메일 발송 실패는 tb_mail 이 따로 맡는다(MailQueueProperty) */
    public record Retry(
            @DefaultValue("5") int attempts,
            @DefaultValue("1s") Duration initialInterval,
            @DefaultValue("60s") Duration maxInterval,
            @DefaultValue("3d") Duration dlqRetention) {}
}
