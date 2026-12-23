package com.thinkfree.drive.event.config;

import com.thinkfree.drive.email.queue.MailDeliveryService;
import com.thinkfree.drive.outbox.model.OutboxEvent;
import com.thinkfree.drive.outbox.model.OutboxMessage;
import com.thinkfree.drive.outbox.model.OutboxTopics;
import com.thinkfree.drive.postprocess.orchestrator.PostProcessingOrchestrator;
import com.thinkfree.drive.postprocess.orchestrator.dto.PostProcessQuotaChangeDto;
import java.util.function.Consumer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import tools.jackson.databind.json.JsonMapper;

/** 메일·용량 경고 이벤트의 컨슈머 — 메시지를 풀어 서비스에 넘기기만 한다 */
@Slf4j
@RequiredArgsConstructor
public class NotificationEventListener {

    private final JsonMapper jsonMapper;
    private final MailDeliveryService mailDeliveryService;
    private final PostProcessingOrchestrator postProcessingOrchestrator;

    @KafkaListener(
            id = "mail",
            groupId = "drive-mail",
            topics = OutboxTopics.MAIL,
            containerFactory = NotificationKafkaConfig.CONTAINER_FACTORY)
    public void onMail(String value) {
        handle(value, m -> mailDeliveryService.deliver(m.aggregateSeq()));
    }

    @KafkaListener(
            id = "mail-bulk",
            groupId = "drive-mail-bulk",
            topics = OutboxTopics.MAIL_BULK,
            containerFactory = NotificationKafkaConfig.CONTAINER_FACTORY)
    public void onBulkMail(String value) {
        handle(value, m -> mailDeliveryService.deliver(m.aggregateSeq()));
    }

    /** 지금 사용량으로 경고 단계를 판정하므로 중복·역순으로 와도 알림은 단계가 오를 때 한 번이다 */
    @KafkaListener(
            id = "user-quota",
            groupId = "drive-user-quota",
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
                    "[Notification] failed, will retry: outboxSeq={}, {}={}",
                    message.outboxSeq(),
                    message.eventType(),
                    message.aggregateSeq(),
                    e);
            throw e;
        }
    }
}
