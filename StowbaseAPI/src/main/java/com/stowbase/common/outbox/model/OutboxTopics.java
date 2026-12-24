package com.stowbase.common.outbox.model;

/**
 * Kafka 토픽 이름(docs/design/document-ai.md §2-2).
 * content·metadata 를 나눈 이유: 큰 파일 추출이 적체돼도 삭제·이동 반영(보안)이 막히지 않게.
 * extracted 를 따로 둔 이유: 임베딩 재시도·모델 교체 때 Tika 재실행 없이 색인 단계만 다시 돌리게.
 */
public final class OutboxTopics {

    public static final String RESOURCE_CONTENT = "stowbase.resource.content";
    public static final String RESOURCE_METADATA = "stowbase.resource.metadata";
    public static final String DOCUMENT_EXTRACTED = "stowbase.document.extracted";

    public static final String USER_QUOTA = "stowbase.user.quota";
    public static final String MAIL = "stowbase.mail";
    public static final String THUMBNAIL = "stowbase.thumbnail";

    /** 재시도를 넘긴 메시지가 가는 토픽 — 원 토픽 + 이 접미사 */
    public static final String DLQ_SUFFIX = ".dlq";

    private OutboxTopics() {}

    public static String dlqOf(String topic) {
        return topic + DLQ_SUFFIX;
    }
}
