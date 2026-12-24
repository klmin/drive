package com.stowbase.content.docai.index;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.util.List;
import org.junit.jupiter.api.Test;

class FileVectorTest {

    @Test
    void 청크_벡터_평균을_길이_1로_맞춘다() {
        float[] centroid = FileVector.centroid(List.of(new float[] {1f, 0f}, new float[] {0f, 1f}));

        assertThat(centroid[0]).isCloseTo((float) Math.sqrt(0.5), within(1e-6f));
        assertThat(centroid[1]).isCloseTo((float) Math.sqrt(0.5), within(1e-6f));
    }

    @Test
    void 청크가_없거나_평균이_0이면_대표_벡터가_없다() {
        assertThat(FileVector.centroid(List.of())).isNull();
        assertThat(FileVector.centroid(List.of(new float[] {1f, 0f}, new float[] {-1f, 0f})))
                .isNull();
    }
}
