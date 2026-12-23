package com.thinkfree.drive.outbox.publisher;

import com.thinkfree.drive.outbox.model.OutboxMessage;
import com.thinkfree.drive.outbox.properties.OutboxProperty;
import lombok.RequiredArgsConstructor;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Kafka 발행 — 토픽은 이벤트 종류가, key 는 대상 seq 가 정한다(같은 파일 이벤트는 같은 파티션에서 순서대로).
 * 묶음을 한꺼번에 보내고(배치 전송) 모든 ack 를 기다린다.
 */
@Component
@RequiredArgsConstructor
public class KafkaOutboxPublisher implements OutboxPublisher {

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final JsonMapper jsonMapper;
    private final OutboxProperty property;

    @Override
    public void publish(List<OutboxMessage> messages) {
        CompletableFuture<?>[] sends = messages.stream()
                .map(m -> kafkaTemplate.send(m.eventType().getTopic(), m.key(), jsonMapper.writeValueAsString(m)))
                .toArray(CompletableFuture[]::new);
        try {
            CompletableFuture.allOf(sends).get(property.publishTimeout().toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("outbox publish interrupted", e);
        } catch (ExecutionException | TimeoutException e) {
            throw new IllegalStateException("outbox publish failed", e);
        }
    }
}
