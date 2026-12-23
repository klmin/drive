package com.thinkfree.drive.docai.index;

import com.thinkfree.drive.docai.config.DocumentAiProperty;
import com.thinkfree.drive.docai.metrics.DocumentAiMetrics;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class HashingEmbedderTest {

    private final HashingEmbedder embedder = new HashingEmbedder(new DocumentAiProperty.Embedding("hash", "x", 64, 16),
                                                                 new DocumentAiMetrics(new SimpleMeterRegistry()));

    @Test
    void 같은_본문은_같은_단위_벡터_비슷한_본문이_더_가깝다() {
        List<float[]> v = embedder.embed(List.of("분기 매출 보고서", "분기 매출 보고서", "3분기 매출 보고", "고양이 사진 모음", ""));

        assertThat(v.get(0)).containsExactly(v.get(1));
        assertThat(dot(v.get(0), v.get(0))).isCloseTo(1.0, org.assertj.core.data.Offset.offset(1e-5));
        assertThat(dot(v.get(0), v.get(2))).isGreaterThan(dot(v.get(0), v.get(3)));
        assertThat(dot(v.get(4), v.get(4))).isEqualTo(1.0);   // 빈 본문도 0 벡터가 아니다
        assertThat(embedder.dimensions()).isEqualTo(64);
    }

    private static double dot(float[] a, float[] b) {
        double sum = 0;
        for (int i = 0; i < a.length; i++) {
            sum += a[i] * b[i];
        }
        return sum;
    }
}
