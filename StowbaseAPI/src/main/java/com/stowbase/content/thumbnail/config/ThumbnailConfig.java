package com.stowbase.content.thumbnail.config;

import com.stowbase.common.outbox.model.OutboxTopics;
import com.stowbase.content.thumbnail.service.ThumbnailGenerator;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.config.TopicConfig;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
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
import tools.jackson.databind.json.JsonMapper;

/**
 * 썸네일 토픽과 워커(docs/design/thumbnail.md). 내용 변경 토픽은 문서 AI·악성코드 검사가 만든 것을 자기 그룹으로 함께 읽는다.
 */
@Configuration(proxyBeanMethods = false)
public class ThumbnailConfig {

    public static final String CONTAINER_FACTORY = "thumbnailContainerFactory";

    /** 두 토픽의 실패가 함께 간다 — 내용 변경 토픽의 DLQ 는 문서 AI 가 쓴다 */
    private static final String DLQ_TOPIC = OutboxTopics.dlqOf(OutboxTopics.THUMBNAIL);

    @Bean
    KafkaAdmin.NewTopics thumbnailTopics(ThumbnailProperty property) {
        return new KafkaAdmin.NewTopics(
                topic(OutboxTopics.THUMBNAIL, property).build(),
                topic(DLQ_TOPIC, property)
                        .config(
                                TopicConfig.RETENTION_MS_CONFIG,
                                String.valueOf(property.retry().dlqRetention().toMillis()))
                        .build());
    }

    private static TopicBuilder topic(String name, ThumbnailProperty property) {
        return TopicBuilder.name(name)
                .partitions(property.topic().partitions())
                .replicas(property.topic().replicas());
    }

    @Bean(CONTAINER_FACTORY)
    ConcurrentKafkaListenerContainerFactory<Object, Object> thumbnailContainerFactory(
            ConcurrentKafkaListenerContainerFactoryConfigurer configurer,
            ConsumerFactory<Object, Object> consumerFactory,
            KafkaTemplate<Object, Object> kafkaTemplate,
            ThumbnailProperty property) {
        var retry = property.retry();
        var backOff = new ExponentialBackOffWithMaxRetries(retry.attempts());
        backOff.setInitialInterval(retry.initialInterval().toMillis());
        backOff.setMultiplier(2.0);
        backOff.setMaxInterval(retry.maxInterval().toMillis());
        var recoverer =
                new DeadLetterPublishingRecoverer(kafkaTemplate, (record, e) -> new TopicPartition(DLQ_TOPIC, -1));

        var factory = new ConcurrentKafkaListenerContainerFactory<Object, Object>();
        configurer.configure(factory, consumerFactory);
        factory.setConcurrency(property.worker().concurrency());
        factory.setCommonErrorHandler(new DefaultErrorHandler(recoverer, backOff));
        return factory;
    }

    @Bean
    @ConditionalOnProperty(name = "stowbase.thumbnail.worker.enabled", havingValue = "true", matchIfMissing = true)
    ThumbnailEventListener thumbnailEventListener(JsonMapper jsonMapper, ThumbnailGenerator generator) {
        return new ThumbnailEventListener(jsonMapper, generator);
    }
}
