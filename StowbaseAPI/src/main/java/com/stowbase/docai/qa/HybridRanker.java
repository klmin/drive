package com.thinkfree.drive.docai.qa;

import com.thinkfree.drive.docai.index.ChunkHit;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 키워드(BM25)·벡터(kNN) 결과를 순위로 합친다 — Reciprocal Rank Fusion: score = Σ 1 / (K + rank).
 * 두 점수는 척도가 달라(BM25 는 상한 없음, 코사인은 0~1) 더하지 않고 순위만 쓴다. 정규화 파이프라인(search pipeline) 없이 OpenSearch 버전과 무관하게 동작한다.
 */
public final class HybridRanker {

    /** RRF 상수 — 원 논문·OpenSearch 기본값 */
    static final int K = 60;

    private HybridRanker() {
    }

    @SafeVarargs
    public static List<ChunkHit> fuse(int size, List<ChunkHit>... rankings) {
        Map<String, Fused> fused = new LinkedHashMap<>();
        for (List<ChunkHit> ranking : rankings) {
            for (int rank = 0; rank < ranking.size(); rank++) {
                ChunkHit hit = ranking.get(rank);
                double score = 1.0 / (K + rank + 1);
                fused.merge(hit.key(), new Fused(hit, score), (a, b) -> new Fused(a.hit(), a.score() + b.score()));
            }
        }
        return fused.values().stream()
                    .sorted(Comparator.comparingDouble(Fused::score).reversed())
                    .limit(size)
                    .map(f -> withScore(f.hit(), f.score()))
                    .toList();
    }

    private static ChunkHit withScore(ChunkHit hit, double score) {
        return new ChunkHit(hit.driveUserSeq(), hit.resourceSeq(), hit.name(), hit.chunkNo(), hit.pageNo(), hit.content(), score);
    }

    private record Fused(ChunkHit hit, double score) {
    }
}
