package com.stowbase.common.outbox.publisher;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.springframework.kafka.core.KafkaAdmin;

class KafkaTopicInitializerTest {

    private final KafkaAdmin kafkaAdmin = mock(KafkaAdmin.class);
    private final KafkaTopicInitializer initializer = new KafkaTopicInitializer(kafkaAdmin);

    @Test
    void 브로커가_늦게_떠도_토픽을_만들_때까지_시도하고_만든_뒤에는_멈춘다() {
        when(kafkaAdmin.initialize())
                .thenThrow(new IllegalStateException("Could not configure topics"))
                .thenReturn(true);

        initializer.ensureTopics();
        initializer.ensureTopics();
        initializer.ensureTopics();

        verify(kafkaAdmin, times(2)).initialize();
    }
}
