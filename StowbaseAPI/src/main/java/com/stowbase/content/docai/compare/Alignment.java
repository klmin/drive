package com.stowbase.content.docai.compare;

import java.util.Arrays;
import java.util.function.IntBinaryOperator;
import java.util.stream.IntStream;

/** 순서를 지키며 닮은 것끼리 짝짓는다 — 닮은 정도의 합이 가장 크게. 닮은 데가 없어도 같은 자리에 남은 것은 차례로 짝짓는다 */
final class Alignment {

    /** 표 하나의 칸 수 상한(메모리) */
    static final int MAX_TABLE = 1_000_000;

    private Alignment() {}

    static boolean fits(int before, int after) {
        return (before + 1L) * (after + 1L) <= MAX_TABLE;
    }

    /** 닮은 정도를 보지 않고 앞에서부터 차례로 짝짓는다 */
    static int[] inOrder(int before, int after) {
        return IntStream.range(0, before).map(b -> b < after ? b : -1).toArray();
    }

    /** @return before 자리마다 짝인 after 자리, 없으면 -1. 짝은 뒤로 갈수록 커진다 */
    static int[] of(int before, int after, IntBinaryOperator similarity) {
        int[] pairs = new int[before];
        Arrays.fill(pairs, -1);
        pairSimilar(pairs, after, similarity);
        fillGaps(pairs, after);
        return pairs;
    }

    private static void pairSimilar(int[] pairs, int after, IntBinaryOperator similarity) {
        int before = pairs.length;
        int width = after + 1;
        int[] alike = new int[before * after];
        int[] best = new int[(before + 1) * width];
        for (int b = before - 1; b >= 0; b--) {
            for (int a = after - 1; a >= 0; a--) {
                int score = similarity.applyAsInt(b, a);
                alike[b * after + a] = score;
                best[b * width + a] = Math.max(
                        score + best[(b + 1) * width + a + 1],
                        Math.max(best[(b + 1) * width + a], best[b * width + a + 1]));
            }
        }
        for (int b = 0, a = 0; b < before && a < after; ) {
            int score = alike[b * after + a];
            if (score > 0 && best[b * width + a] == score + best[(b + 1) * width + a + 1]) {
                pairs[b++] = a++;
            } else if (best[(b + 1) * width + a] >= best[b * width + a + 1]) {
                b++;
            } else {
                a++;
            }
        }
    }

    private static void fillGaps(int[] pairs, int after) {
        int free = 0;
        for (int b = 0; b < pairs.length; b++) {
            if (pairs[b] >= 0) {
                free = pairs[b] + 1;
                continue;
            }
            int next = b;
            while (next < pairs.length && pairs[next] < 0) {
                next++;
            }
            int limit = next < pairs.length ? pairs[next] : after;
            for (; b < next && free < limit; b++) {
                pairs[b] = free++;
            }
            b = next - 1;
        }
    }
}
