package com.stowbase.content.thumbnail.config;

import com.stowbase.common.outbox.model.OutboxMessage;
import com.stowbase.common.outbox.model.OutboxTopics;
import com.stowbase.content.thumbnail.service.ThumbnailGenerator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import tools.jackson.databind.json.JsonMapper;

/**
 * 내용 변경·썸네일 요청 → 생성. 토픽마다 컨슈머를 따로 둔다 — 대량 업로드가 밀려도 지금 보고 있는 파일이 먼저 나오게.
 */
@Slf4j
@RequiredArgsConstructor
public class ThumbnailEventListener {

    private final JsonMapper jsonMapper;
    private final ThumbnailGenerator generator;

    @KafkaListener(
            id = "thumbnail-content",
            groupId = "stowbase-thumbnail-content",
            topics = OutboxTopics.RESOURCE_CONTENT,
            containerFactory = ThumbnailConfig.CONTAINER_FACTORY)
    public void onContent(String value) {
        generate(value);
    }

    @KafkaListener(
            id = "thumbnail-request",
            groupId = "stowbase-thumbnail-request",
            topics = OutboxTopics.THUMBNAIL,
            containerFactory = ThumbnailConfig.CONTAINER_FACTORY)
    public void onRequest(String value) {
        generate(value);
    }

    private void generate(String value) {
        OutboxMessage message = jsonMapper.readValue(value, OutboxMessage.class);
        try {
            generator.generate(message.userSeq(), message.aggregateSeq());
        } catch (RuntimeException e) {
            log.warn(
                    "[Thumbnail] failed, will retry: outboxSeq={}, resource={}, user={}",
                    message.outboxSeq(),
                    message.aggregateSeq(),
                    message.userSeq(),
                    e);
            throw e;
        }
    }
}
