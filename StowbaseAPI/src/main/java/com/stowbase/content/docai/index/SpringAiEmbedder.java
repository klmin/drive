package com.stowbase.content.docai.index;

import com.stowbase.content.docai.config.DocumentAiProperty;
import com.stowbase.content.docai.metrics.DocumentAiMetrics;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;
import org.springframework.ai.openai.OpenAiEmbeddingOptions;

/** Spring AI EmbeddingModel(OpenAI) — 호출 수·토큰·실패(429 포함)를 지표로 남긴다. 재시도는 Spring AI 재시도 + 컨슈머 재시도 */
@RequiredArgsConstructor
public class SpringAiEmbedder implements Embedder {

    private final EmbeddingModel embeddingModel;
    private final DocumentAiProperty.Embedding property;
    private final DocumentAiMetrics metrics;

    @Override
    public List<float[]> embed(List<String> texts) {
        var options = OpenAiEmbeddingOptions.builder()
                .model(property.model())
                .dimensions(property.dimensions())
                .build();
        EmbeddingResponse response;
        try {
            response = embeddingModel.call(new EmbeddingRequest(texts, options));
        } catch (RuntimeException e) {
            metrics.embeddingFailed(e);
            throw e;
        }
        var usage = response.getMetadata().getUsage();
        metrics.embeddingCalled(
                texts.size(), usage == null || usage.getPromptTokens() == null ? 0 : usage.getPromptTokens());
        return response.getResults().stream().map(r -> r.getOutput()).toList();
    }

    @Override
    public String modelName() {
        return property.model();
    }

    @Override
    public int dimensions() {
        return property.dimensions();
    }
}
