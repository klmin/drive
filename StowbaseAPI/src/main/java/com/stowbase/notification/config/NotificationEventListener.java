package com.stowbase.notification.config;

import com.stowbase.common.outbox.model.OutboxMessage;
import com.stowbase.common.outbox.model.OutboxTopics;
import com.stowbase.notification.email.queue.MailWorker;
import java.util.function.Consumer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import tools.jackson.databind.json.JsonMapper;

/** 메일 이벤트의 컨슈머 — 메시지를 풀어 서비스에 넘기기만 한다 */
@Slf4j
@RequiredArgsConstructor
public class NotificationEventListener {

    private final JsonMapper jsonMapper;
    private final MailWorker mailWorker;

    /** 깨우기만 한다 — 발송은 컨슈머 스레드 밖에서(MailWorker) */
    @KafkaListener(
            id = "mail",
            groupId = "stowbase-mail",
            topics = OutboxTopics.MAIL,
            containerFactory = NotificationKafkaConfig.CONTAINER_FACTORY)
    public void onMail(String value) {
        handle(value, m -> mailWorker.wake(m.aggregateSeq()));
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
