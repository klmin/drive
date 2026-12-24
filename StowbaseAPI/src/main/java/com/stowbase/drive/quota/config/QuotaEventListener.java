package com.stowbase.drive.quota.config;

import com.stowbase.common.outbox.model.OutboxEvent;
import com.stowbase.common.outbox.model.OutboxMessage;
import com.stowbase.common.outbox.model.OutboxTopics;
import com.stowbase.drive.postprocess.orchestrator.PostProcessingOrchestrator;
import com.stowbase.drive.postprocess.orchestrator.dto.PostProcessQuotaChangeDto;
import com.stowbase.notification.config.NotificationKafkaConfig;
import java.util.function.Consumer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** 사용량이 늘어난 이벤트의 컨슈머 — 경고 단계 판정은 용량이 맡고, 토픽·재시도 설정은 알림 워커와 함께 쓴다 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "stowbase.notification.worker.enabled", havingValue = "true", matchIfMissing = true)
public class QuotaEventListener {

    private final JsonMapper jsonMapper;
    private final PostProcessingOrchestrator postProcessingOrchestrator;

    /** 지금 사용량으로 경고 단계를 판정하므로 중복·역순으로 와도 알림은 단계가 오를 때 한 번이다 */
    @KafkaListener(
            id = "user-quota",
            groupId = "stowbase-user-quota",
            topics = OutboxTopics.USER_QUOTA,
            containerFactory = NotificationKafkaConfig.CONTAINER_FACTORY)
    public void onQuotaUsed(String value) {
        handle(
                value,
                m -> postProcessingOrchestrator.processQuotaIncreaseAndNotify(new PostProcessQuotaChangeDto(
                        m.userSeq(), m.intPayload(OutboxEvent.ACTOR_USER_SEQ), m.occurredAt())));
    }

    private void handle(String value, Consumer<OutboxMessage> work) {
        OutboxMessage message = jsonMapper.readValue(value, OutboxMessage.class);
        try {
            work.accept(message);
        } catch (RuntimeException e) {
            log.warn(
                    "[Quota] failed, will retry: outboxSeq={}, {}={}",
                    message.outboxSeq(),
                    message.eventType(),
                    message.aggregateSeq(),
                    e);
            throw e;
        }
    }
}
