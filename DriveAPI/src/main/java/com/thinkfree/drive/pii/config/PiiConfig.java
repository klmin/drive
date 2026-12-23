package com.thinkfree.drive.pii.config;

import com.thinkfree.drive.docai.config.DocumentAiProperty;
import com.thinkfree.drive.docai.repository.DocumentRepository;
import com.thinkfree.drive.docai.source.DocumentSourceReader;
import com.thinkfree.drive.pii.detect.PiiDetector;
import com.thinkfree.drive.pii.policy.PiiTenantPolicy;
import com.thinkfree.drive.pii.scan.PiiMetrics;
import com.thinkfree.drive.pii.scan.PiiScanRepository;
import com.thinkfree.drive.pii.scan.PiiScanService;
import com.thinkfree.drive.pii.share.PiiExposureAlerts;
import io.micrometer.core.instrument.MeterRegistry;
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
 * 민감정보 탐지 — 문서 AI 파이프라인(drive.document.enabled)에 컨슈머 그룹 하나를 더 붙인다.
 * 재시도 설정은 문서 AI 토픽과 같게, DLQ 는 따로 둔다(문서 AI DLQ 를 다시 넣을 때 탐지가 섞이지 않게).
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "drive.document.enabled", havingValue = "true")
public class PiiConfig {

    public static final String CONTAINER_FACTORY = "piiContainerFactory";
    public static final String DLQ_TOPIC = "drive.pii.scan.dlq";

    @Bean
    PiiDetector piiDetector() {
        return PiiDetector.standard();
    }

    @Bean
    PiiMetrics piiMetrics(MeterRegistry meterRegistry) {
        return new PiiMetrics(meterRegistry);
    }

    @Bean
    PiiScanService piiScanService(
            DocumentSourceReader sourceReader,
            DocumentRepository documentRepository,
            PiiScanRepository scanRepository,
            PiiTenantPolicy tenantPolicy,
            PiiDetector detector,
            PiiProperty property,
            PiiMetrics metrics,
            PiiExposureAlerts exposureAlerts) {
        return new PiiScanService(
                sourceReader,
                documentRepository,
                scanRepository,
                tenantPolicy,
                detector,
                property.lowThreshold(),
                metrics,
                exposureAlerts);
    }

    @Bean
    KafkaAdmin.NewTopics piiTopics(DocumentAiProperty documentAiProperty) {
        var topic = documentAiProperty.topic();
        return new KafkaAdmin.NewTopics(TopicBuilder.name(DLQ_TOPIC)
                .partitions(topic.partitions())
                .replicas(topic.replicas())
                .config(
                        TopicConfig.RETENTION_MS_CONFIG,
                        String.valueOf(topic.dlqRetention().toMillis()))
                .build());
    }

    @Bean(CONTAINER_FACTORY)
    ConcurrentKafkaListenerContainerFactory<Object, Object> piiContainerFactory(
            ConcurrentKafkaListenerContainerFactoryConfigurer configurer,
            ConsumerFactory<Object, Object> consumerFactory,
            KafkaTemplate<Object, Object> kafkaTemplate,
            DocumentAiProperty documentAiProperty,
            PiiProperty property) {
        var topic = documentAiProperty.topic();
        var backOff = new ExponentialBackOffWithMaxRetries(topic.retryAttempts());
        backOff.setInitialInterval(topic.retryInitialInterval().toMillis());
        backOff.setMultiplier(2.0);
        backOff.setMaxInterval(topic.retryMaxInterval().toMillis());
        var recoverer =
                new DeadLetterPublishingRecoverer(kafkaTemplate, (record, e) -> new TopicPartition(DLQ_TOPIC, -1));

        var factory = new ConcurrentKafkaListenerContainerFactory<Object, Object>();
        configurer.configure(factory, consumerFactory);
        factory.setConcurrency(property.concurrency());
        factory.setCommonErrorHandler(new DefaultErrorHandler(recoverer, backOff));
        return factory;
    }

    @Bean
    @ConditionalOnProperty(name = "drive.document.worker.enabled", havingValue = "true", matchIfMissing = true)
    PiiEventListener piiEventListener(JsonMapper jsonMapper, PiiScanService scanService) {
        return new PiiEventListener(jsonMapper, scanService);
    }
}
