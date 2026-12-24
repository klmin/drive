package com.stowbase.content.docai.qa;

import static org.assertj.core.api.Assertions.assertThat;

import com.stowbase.content.docai.index.ChunkHit;
import java.util.List;
import org.junit.jupiter.api.Test;

class HybridRankerTest {

    @Test
    void 두_검색에_모두_나온_청크가_한쪽_1등보다_앞선다() {
        var keyword = List.of(hit(1, 0), hit(2, 0), hit(3, 0));
        var vector = List.of(hit(4, 0), hit(2, 0), hit(5, 0));

        List<ChunkHit> fused = HybridRanker.fuse(10, keyword, vector);

        assertThat(fused).extracting(ChunkHit::resourceSeq).containsExactly(2L, 1L, 4L, 3L, 5L);
        assertThat(fused.getFirst().score()).isEqualTo(2.0 / (HybridRanker.K + 2));
    }

    @Test
    void 같은_파일이라도_청크가_다르면_따로_센다_그리고_size_만큼만() {
        var keyword = List.of(hit(1, 0), hit(1, 1), hit(1, 2));

        assertThat(HybridRanker.fuse(2, keyword, List.of()))
                .extracting(ChunkHit::chunkNo)
                .containsExactly(0, 1);
    }

    static ChunkHit hit(long resourceSeq, int chunkNo) {
        return new ChunkHit(
                7, resourceSeq, "f" + resourceSeq, chunkNo, null, "content " + resourceSeq + "-" + chunkNo, 1.0);
    }
}
