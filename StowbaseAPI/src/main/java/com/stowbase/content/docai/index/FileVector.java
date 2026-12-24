package com.stowbase.content.docai.index;

import java.util.Arrays;
import java.util.List;

/**
 * 파일 대표 벡터 — 청크 벡터의 평균(centroid)을 길이 1로 맞춘 것. 유사 문서는 이 벡터끼리 비교한다.
 * <p>
 * 청크마다 비교해 합치는 방식보다 질의가 한 번(kNN 1회)이고 파일 수만큼만 색인이 는다. 대신 주제가 여럿인 긴 문서는
 * 평균이 흐려져 덜 비슷하게 나온다 — 유사 문서는 '전체적으로 비슷한 문서'를 찾는 기능이라 받아들인다.
 */
public final class FileVector {

    private FileVector() {}

    /** @return 청크·벡터가 없거나 평균이 0 벡터면 null(코사인 공간은 0 벡터를 받지 않는다) */
    public static float[] centroid(List<float[]> vectors) {
        if (vectors.isEmpty() || vectors.getFirst() == null) {
            return null;
        }
        double[] sum = new double[vectors.getFirst().length];
        for (float[] v : vectors) {
            for (int i = 0; i < sum.length; i++) {
                sum[i] += v[i];
            }
        }
        double norm = Math.sqrt(Arrays.stream(sum).map(x -> x * x).sum());
        if (norm == 0) {
            return null;
        }
        float[] unit = new float[sum.length];
        for (int i = 0; i < sum.length; i++) {
            unit[i] = (float) (sum[i] / norm);
        }
        return unit;
    }
}
