package com.stowbase.content.pii.config;

import com.stowbase.common.outbox.model.OutboxMessage;
import com.stowbase.common.outbox.model.OutboxTopics;
import com.stowbase.content.pii.scan.PiiScanService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import tools.jackson.databind.json.JsonMapper;

/** 추출 완료 이벤트 → 민감정보 탐지. 색인기와 다른 컨슈머 그룹이라 서로 막지 않는다. 실패는 재시도·DLQ 가 맡는다 */
@Slf4j
@RequiredArgsConstructor
public class PiiEventListener {

    private final JsonMapper jsonMapper;
    private final PiiScanService scanService;

    @KafkaListener(
            id = "pii-scan",
            groupId = "stowbase-pii-scan",
            topics = OutboxTopics.DOCUMENT_EXTRACTED,
            containerFactory = PiiConfig.CONTAINER_FACTORY)
    public void onExtracted(String value) {
        OutboxMessage message = jsonMapper.readValue(value, OutboxMessage.class);
        try {
            scanService.scan(message.userSeq(), message.aggregateSeq());
        } catch (RuntimeException e) {
            log.warn(
                    "[PiiScan] failed, will retry: outboxSeq={}, resource={}, user={}",
                    message.outboxSeq(),
                    message.aggregateSeq(),
                    message.userSeq(),
                    e);
            throw e;
        }
    }
}
