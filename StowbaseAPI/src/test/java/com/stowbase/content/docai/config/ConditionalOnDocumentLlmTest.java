package com.stowbase.content.docai.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** 조건 애너테이션과 {@link DocumentAiProperty.Embedding#isConfigured()} 가 같은 판정을 하는지 */
class ConditionalOnDocumentLlmTest {

    @ParameterizedTest
    @CsvSource({"none, false", "NONE, false", "'', false", "' ', false", "hash, true", "openai, true"})
    void 제공자가_없거나_비어_있으면_LLM_빈을_두지_않는다(String provider, boolean configured) {
        assertThat(new DocumentAiProperty.Embedding(provider, "m", 64, 64).isConfigured())
                .isEqualTo(configured);

        new ApplicationContextRunner()
                .withUserConfiguration(LlmConfig.class)
                .withPropertyValues("stowbase.document.embedding.provider=" + provider)
                .run(context -> assertThat(context.containsBean("llm")).isEqualTo(configured));
    }

    @Configuration
    @ConditionalOnDocumentLlm
    static class LlmConfig {
        @Bean
        String llm() {
            return "llm";
        }
    }
}
