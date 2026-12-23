package com.thinkfree.drive.outbox.publisher;

import com.thinkfree.drive.scheduler.annotation.ConditionalOnBatchScheduler;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 선언한 토픽을 만들 때까지 다시 시도한다. KafkaAdmin 은 기동 때 한 번만 만들기 때문에,
 * 브로커가 앱보다 늦게 뜨면 재기동 전까지 토픽이 없거나 브로커 기본 설정으로 만들어진다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnBatchScheduler
@ConditionalOnProperty(name = "spring.kafka.admin.auto-create", havingValue = "true", matchIfMissing = true)
public class KafkaTopicInitializer {

    private final KafkaAdmin kafkaAdmin;
    private volatile boolean ready;

    @Scheduled(fixedDelayString = "PT1M")
    public void ensureTopics() {
        if (ready) {
            return;
        }
        ready = tryInitialize();
        if (!ready) {
            log.warn("[KafkaTopic] broker not available — events stay in the outbox, retrying in 1m");
        }
    }

    /** 기동 뒤의 initialize() 는 브로커가 없으면 false 가 아니라 예외를 던진다 */
    private boolean tryInitialize() {
        try {
            return kafkaAdmin.initialize();
        } catch (RuntimeException e) {
            log.debug("[KafkaTopic] initialize failed", e);
            return false;
        }
    }
}
