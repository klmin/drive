package com.stowbase.content.docai.index;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class NoEmbedderTest {

    private final NoEmbedder embedder = new NoEmbedder();

    @Test
    void 청크_수만큼_null_을_주고_대표_벡터도_없다() {
        List<float[]> vectors = embedder.embed(List.of("a", "b"));

        assertThat(vectors).containsExactly(null, null);
        assertThat(FileVector.centroid(vectors)).isNull();
    }

    @Test
    void 모델_이름이_다른_임베더와_달라_제공자를_넣으면_다시_색인된다() {
        assertThat(embedder.modelName()).isNotEqualTo(HashingEmbedder.MODEL).isEqualTo("none");
    }
}
