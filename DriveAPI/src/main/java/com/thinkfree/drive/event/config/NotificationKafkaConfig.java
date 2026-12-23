package com.thinkfree.drive.event.config;

import com.thinkfree.drive.email.queue.MailDeliveryService;
import com.thinkfree.drive.outbox.model.OutboxTopics;
import com.thinkfree.drive.postprocess.orchestrator.PostProcessingOrchestrator;
import java.util.stream.Stream;
import org.apache.kafka.clients.admin.NewTopic;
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

/** 메일 발송·용량 경고 토픽과 워커(docs/design/mail-queue.md) */
@Configuration(proxyBeanMethods = false)
public class NotificationKafkaConfig {

    public static final String CONTAINER_FACTORY = "notificationContainerFactory";

    @Bean
    KafkaAdmin.NewTopics notificationTopics(NotificationWorkerProperty property) {
        return new KafkaAdmin.NewTopics(Stream.of(OutboxTopics.MAIL, OutboxTopics.MAIL_BULK, OutboxTopics.USER_QUOTA)
                .flatMap(name -> Stream.of(topic(name, property).build(), dlq(name, property)))
                .toArray(NewTopic[]::new));
    }

    private static TopicBuilder topic(String name, NotificationWorkerProperty property) {
        return TopicBuilder.name(name)
                .partitions(property.topic().partitions())
                .replicas(property.topic().replicas());
    }

    private static NewTopic dlq(String source, NotificationWorkerProperty property) {
        return topic(OutboxTopics.dlqOf(source), property)
                .config(
                        TopicConfig.RETENTION_MS_CONFIG,
                        String.valueOf(property.retry().dlqRetention().toMillis()))
                .build();
    }

    @Bean(CONTAINER_FACTORY)
    ConcurrentKafkaListenerContainerFactory<Object, Object> notificationContainerFactory(
            ConcurrentKafkaListenerContainerFactoryConfigurer configurer,
            ConsumerFactory<Object, Object> consumerFactory,
            KafkaTemplate<Object, Object> kafkaTemplate,
            NotificationWorkerProperty property) {
        var retry = property.retry();
        var backOff = new ExponentialBackOffWithMaxRetries(retry.attempts());
        backOff.setInitialInterval(retry.initialInterval().toMillis());
        backOff.setMultiplier(2.0);
        backOff.setMaxInterval(retry.maxInterval().toMillis());
        var recoverer = new DeadLetterPublishingRecoverer(
                kafkaTemplate, (record, e) -> new TopicPartition(OutboxTopics.dlqOf(record.topic()), -1));

        var factory = new ConcurrentKafkaListenerContainerFactory<Object, Object>();
        configurer.configure(factory, consumerFactory);
        factory.setConcurrency(property.worker().concurrency());
        factory.setCommonErrorHandler(new DefaultErrorHandler(recoverer, backOff));
        return factory;
    }

    @Bean
    @ConditionalOnProperty(name = "drive.notification.worker.enabled", havingValue = "true", matchIfMissing = true)
    NotificationEventListener notificationEventListener(
            JsonMapper jsonMapper,
            MailDeliveryService mailDeliveryService,
            PostProcessingOrchestrator postProcessingOrchestrator) {
        return new NotificationEventListener(jsonMapper, mailDeliveryService, postProcessingOrchestrator);
    }
}
