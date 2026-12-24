package com.stowbase.content.docai.config;

import com.stowbase.common.outbox.model.OutboxTopics;
import com.stowbase.content.docai.llm.LlmOutputTruncatedException;
import java.util.List;
import java.util.stream.Stream;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.config.TopicConfig;
import org.springframework.boot.kafka.autoconfigure.ConcurrentKafkaListenerContainerFactoryConfigurer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.support.ExponentialBackOffWithMaxRetries;

/**
 * 문서 AI 토픽·컨슈머 컨테이너. 토픽은 기동 시 KafkaAdmin 이 없으면 만든다(브로커가 없으면 경고만, 기동은 계속).
 * 컨테이너 팩토리는 단계마다 따로 — 동시성이 다르고(추출 2·색인 4·분류 1·메타 2), 랙 지표가 컨슈머 그룹별로 나온다.
 * 재시도: 지수 백오프 n 회 → {토픽}.dlq. 파일 자체 문제는 서비스가 상태로 남기고 정상 소비하므로 여기 오는 것은 인프라 장애다.
 * DLQ 는 보관 기간·용량 상한을 둔다(설계 §9). 이미 있는 토픽에도 반영하려면 spring.kafka.admin.modify-topic-configs=true.
 */
@Configuration(proxyBeanMethods = false)
public class DocumentAiKafkaConfig {

    public static final String CONTENT_FACTORY = "docaiContentContainerFactory";
    public static final String EXTRACTED_FACTORY = "docaiExtractedContainerFactory";
    public static final String LABEL_FACTORY = "docaiLabelContainerFactory";
    public static final String METADATA_FACTORY = "docaiMetadataContainerFactory";

    @Bean
    KafkaAdmin.NewTopics docaiTopics(DocumentAiProperty property) {
        return new KafkaAdmin.NewTopics(topics(property.topic()).toArray(NewTopic[]::new));
    }

    /** 단계 토픽와 각각의 DLQ */
    static List<NewTopic> topics(DocumentAiProperty.Topic topic) {
        return Stream.of(OutboxTopics.RESOURCE_CONTENT, OutboxTopics.RESOURCE_METADATA, OutboxTopics.DOCUMENT_EXTRACTED)
                .flatMap(name -> Stream.of(builder(name, topic).build(), dlq(name, topic)))
                .toList();
    }

    private static TopicBuilder builder(String name, DocumentAiProperty.Topic topic) {
        return TopicBuilder.name(name).partitions(topic.partitions()).replicas(topic.replicas());
    }

    private static NewTopic dlq(String source, DocumentAiProperty.Topic topic) {
        return builder(OutboxTopics.dlqOf(source), topic)
                .config(
                        TopicConfig.RETENTION_MS_CONFIG,
                        String.valueOf(topic.dlqRetention().toMillis()))
                .config(
                        TopicConfig.RETENTION_BYTES_CONFIG,
                        String.valueOf(topic.dlqRetentionBytes().toBytes()))
                .build();
    }

    @Bean
    DefaultErrorHandler docaiErrorHandler(KafkaTemplate<Object, Object> kafkaTemplate, DocumentAiProperty property) {
        var topic = property.topic();
        var recoverer = new DeadLetterPublishingRecoverer(
                kafkaTemplate, (record, e) -> new TopicPartition(OutboxTopics.dlqOf(record.topic()), -1));
        var backOff = new ExponentialBackOffWithMaxRetries(topic.retryAttempts());
        backOff.setInitialInterval(topic.retryInitialInterval().toMillis());
        backOff.setMultiplier(2.0);
        backOff.setMaxInterval(topic.retryMaxInterval().toMillis());
        var handler = new DefaultErrorHandler(recoverer, backOff);
        handler.addNotRetryableExceptions(LlmOutputTruncatedException.class);
        return handler;
    }

    @Bean(CONTENT_FACTORY)
    ConcurrentKafkaListenerContainerFactory<Object, Object> docaiContentContainerFactory(
            ConcurrentKafkaListenerContainerFactoryConfigurer configurer,
            ConsumerFactory<Object, Object> consumerFactory,
            DefaultErrorHandler docaiErrorHandler,
            DocumentAiProperty property) {
        return factory(
                configurer,
                consumerFactory,
                docaiErrorHandler,
                property.worker().extractConcurrency());
    }

    @Bean(EXTRACTED_FACTORY)
    ConcurrentKafkaListenerContainerFactory<Object, Object> docaiExtractedContainerFactory(
            ConcurrentKafkaListenerContainerFactoryConfigurer configurer,
            ConsumerFactory<Object, Object> consumerFactory,
            DefaultErrorHandler docaiErrorHandler,
            DocumentAiProperty property) {
        return factory(
                configurer,
                consumerFactory,
                docaiErrorHandler,
                property.worker().indexConcurrency());
    }

    @Bean(LABEL_FACTORY)
    ConcurrentKafkaListenerContainerFactory<Object, Object> docaiLabelContainerFactory(
            ConcurrentKafkaListenerContainerFactoryConfigurer configurer,
            ConsumerFactory<Object, Object> consumerFactory,
            DefaultErrorHandler docaiErrorHandler,
            DocumentAiProperty property) {
        return factory(
                configurer, consumerFactory, docaiErrorHandler, property.label().concurrency());
    }

    @Bean(METADATA_FACTORY)
    ConcurrentKafkaListenerContainerFactory<Object, Object> docaiMetadataContainerFactory(
            ConcurrentKafkaListenerContainerFactoryConfigurer configurer,
            ConsumerFactory<Object, Object> consumerFactory,
            DefaultErrorHandler docaiErrorHandler,
            DocumentAiProperty property) {
        return factory(
                configurer,
                consumerFactory,
                docaiErrorHandler,
                property.worker().metadataConcurrency());
    }

    private static ConcurrentKafkaListenerContainerFactory<Object, Object> factory(
            ConcurrentKafkaListenerContainerFactoryConfigurer configurer,
            ConsumerFactory<Object, Object> consumerFactory,
            DefaultErrorHandler errorHandler,
            int concurrency) {
        var factory = new ConcurrentKafkaListenerContainerFactory<Object, Object>();
        configurer.configure(factory, consumerFactory);
        factory.setConcurrency(concurrency);
        factory.setCommonErrorHandler(errorHandler);
        return factory;
    }
}
