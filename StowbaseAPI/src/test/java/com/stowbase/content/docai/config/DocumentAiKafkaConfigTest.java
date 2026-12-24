package com.stowbase.content.docai.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.stowbase.common.outbox.model.OutboxTopics;
import java.time.Duration;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.config.TopicConfig;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;
import org.springframework.boot.kafka.autoconfigure.ConcurrentKafkaListenerContainerFactoryConfigurer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.util.unit.DataSize;

class DocumentAiKafkaConfigTest {

    private final DocumentAiProperty.Topic topic = new DocumentAiProperty.Topic(
            6,
            (short) 1,
            5,
            Duration.ofSeconds(1),
            Duration.ofSeconds(60),
            Duration.ofDays(3),
            DataSize.ofMegabytes(256));

    @Test
    void DLQ_에만_보관_기간과_용량_상한을_둔다() {
        Map<String, NewTopic> topics = DocumentAiKafkaConfig.topics(topic).stream()
                .collect(Collectors.toMap(NewTopic::name, Function.identity()));

        assertThat(topics).hasSize(6);
        assertThat(topics.get(OutboxTopics.dlqOf(OutboxTopics.DOCUMENT_EXTRACTED))
                        .configs())
                .containsEntry(
                        TopicConfig.RETENTION_MS_CONFIG,
                        String.valueOf(Duration.ofDays(3).toMillis()))
                .containsEntry(
                        TopicConfig.RETENTION_BYTES_CONFIG,
                        String.valueOf(DataSize.ofMegabytes(256).toBytes()));
        assertThat(topics.get(OutboxTopics.DOCUMENT_EXTRACTED).configs()).isNullOrEmpty();
        assertThat(topics.values())
                .allSatisfy(t -> assertThat(t.numPartitions()).isEqualTo(6));
    }

    @Test
    void 분류는_색인과_따로_기본_한_줄로_돈다() {
        var property = new Binder(new MapConfigurationPropertySource(Map.of("worker.index-concurrency", "4")))
                .bind("", DocumentAiProperty.class)
                .get();

        var factory = new DocumentAiKafkaConfig()
                .docaiLabelContainerFactory(
                        mock(ConcurrentKafkaListenerContainerFactoryConfigurer.class),
                        mock(),
                        mock(DefaultErrorHandler.class),
                        property);

        assertThat(ReflectionTestUtils.getField(factory, "concurrency")).isEqualTo(1);
        assertThat(property.label().maxOutputTokens()).isEqualTo(1000);
    }
}
