package com.stowbase.content.docai.label;

import com.stowbase.common.outbox.model.OutboxMessage;
import com.stowbase.common.outbox.model.OutboxTopics;
import com.stowbase.content.docai.config.DocumentAiKafkaConfig;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import tools.jackson.databind.json.JsonMapper;

/** 추출 완료 이벤트 → 분류. 색인기와 다른 컨슈머 그룹이라 LLM 이 느리거나 죽어도 검색 반영을 막지 않는다. 실패는 재시도·DLQ 가 맡는다 */
@Slf4j
@RequiredArgsConstructor
public class DocumentLabelListener {

    private final JsonMapper jsonMapper;
    private final DocumentLabelService labelService;

    @KafkaListener(
            id = "docai-label",
            groupId = "stowbase-docai-label",
            topics = OutboxTopics.DOCUMENT_EXTRACTED,
            containerFactory = DocumentAiKafkaConfig.LABEL_FACTORY)
    public void onExtracted(String value) {
        OutboxMessage message = jsonMapper.readValue(value, OutboxMessage.class);
        try {
            labelService.label(message.userSeq(), message.aggregateSeq());
        } catch (RuntimeException e) {
            log.warn(
                    "[DocumentLabel] failed: outboxSeq={}, resource={}, user={}",
                    message.outboxSeq(),
                    message.aggregateSeq(),
                    message.userSeq(),
                    e);
            throw e;
        }
    }
}
