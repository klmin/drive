package com.stowbase.content.docai.config;

import com.stowbase.common.outbox.model.OutboxEvent;
import com.stowbase.common.outbox.model.OutboxMessage;
import com.stowbase.common.outbox.model.OutboxTopics;
import com.stowbase.content.docai.extract.DocumentExtractionService;
import com.stowbase.content.docai.index.DocumentIndexingService;
import com.stowbase.content.docai.metadata.DocumentMetadataService;
import java.util.function.Consumer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import tools.jackson.databind.json.JsonMapper;

/**
 * 문서 토픽들의 컨슈머 — 메시지(outbox 행 JSON)를 풀어 단계별 서비스에 넘기기만 한다.
 * 컨슈머 그룹을 단계마다 나눠 랙을 따로 본다. 워커 토글(stowbase.document.worker.enabled)이 꺼진 WAS 에는 이 빈이 없다.
 */
@Slf4j
@RequiredArgsConstructor
public class DocumentEventListener {

    private final JsonMapper jsonMapper;
    private final DocumentExtractionService extractionService;
    private final DocumentIndexingService indexingService;
    private final DocumentMetadataService metadataService;

    @KafkaListener(
            id = "docai-extract",
            groupId = "stowbase-docai-extract",
            topics = OutboxTopics.RESOURCE_CONTENT,
            containerFactory = DocumentAiKafkaConfig.CONTENT_FACTORY)
    public void onContent(String value) {
        handle("extract", value, m -> extractionService.extract(m.userSeq(), m.aggregateSeq(), m.occurredAt()));
    }

    @KafkaListener(
            id = "docai-index",
            groupId = "stowbase-docai-index",
            topics = OutboxTopics.DOCUMENT_EXTRACTED,
            containerFactory = DocumentAiKafkaConfig.EXTRACTED_FACTORY)
    public void onExtracted(String value) {
        handle(
                "index",
                value,
                m -> indexingService.index(
                        m.userSeq(),
                        m.aggregateSeq(),
                        m.instantPayload(OutboxEvent.SOURCE_AT, m.occurredAt()),
                        m.booleanPayload(OutboxEvent.REINDEX)));
    }

    @KafkaListener(
            id = "docai-metadata",
            groupId = "stowbase-docai-metadata",
            topics = OutboxTopics.RESOURCE_METADATA,
            containerFactory = DocumentAiKafkaConfig.METADATA_FACTORY)
    public void onMetadata(String value) {
        handle("metadata", value, metadataService::apply);
    }

    /** 실패는 재시도·DLQ 가 맡는다 — 재시도마다 원인을 남긴다(에러 핸들러는 소진 시에만 기록) */
    private void handle(String stage, String value, Consumer<OutboxMessage> work) {
        OutboxMessage message = jsonMapper.readValue(value, OutboxMessage.class);
        try {
            work.accept(message);
        } catch (RuntimeException e) {
            log.warn(
                    "[DocumentAI] {} failed, will retry: outboxSeq={}, {}={}, user={}",
                    stage,
                    message.outboxSeq(),
                    message.eventType(),
                    message.aggregateSeq(),
                    message.userSeq(),
                    e);
            throw e;
        }
    }
}
