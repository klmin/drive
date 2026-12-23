package com.thinkfree.drive.docai.index;

import com.thinkfree.drive.docai.config.DocumentAiProperty;
import com.thinkfree.drive.docai.metrics.DocumentAiMetrics;
import lombok.RequiredArgsConstructor;

import java.util.List;
import java.util.Locale;

/**
 * 외부 호출 없는 로컬 임베딩(feature hashing of 글자 바이그램) — 개발·테스트·부하 측정 전용(provider=hash).
 * 의미 검색 품질은 없다(어휘가 겹치는 정도만 반영). 운영에서 쓰지 않는다.
 */
@RequiredArgsConstructor
public class HashingEmbedder implements Embedder {

    public static final String MODEL = "local-hash-bigram";

    private final int dimensions;
    private final DocumentAiMetrics metrics;

    public HashingEmbedder(DocumentAiProperty.Embedding property, DocumentAiMetrics metrics) {
        this(property.dimensions(), metrics);
    }

    @Override
    public List<float[]> embed(List<String> texts) {
        metrics.embeddingCalled(texts.size(), 0);
        return texts.stream().map(this::embedOne).toList();
    }

    float[] embedOne(String text) {
        float[] vector = new float[dimensions];
        String normalized = text.toLowerCase(Locale.ROOT);
        for (int i = 0; i + 1 < normalized.length(); i++) {
            char a = normalized.charAt(i);
            char b = normalized.charAt(i + 1);
            if (Character.isWhitespace(a) || Character.isWhitespace(b)) {
                continue;
            }
            int hash = 31 * a + b;
            int slot = Math.floorMod(hash * 0x9E3779B1, dimensions);
            vector[slot] += (hash & 1) == 0 ? 1f : -1f;
        }
        double norm = 0;
        for (float v : vector) {
            norm += v * v;
        }
        if (norm == 0) {
            vector[0] = 1f;   // 빈 본문 — cosine 계산이 0 벡터에서 깨지지 않게
            return vector;
        }
        float inv = (float) (1 / Math.sqrt(norm));
        for (int i = 0; i < vector.length; i++) {
            vector[i] *= inv;
        }
        return vector;
    }

    @Override
    public String modelName() {
        return MODEL;
    }

    @Override
    public int dimensions() {
        return dimensions;
    }
}
