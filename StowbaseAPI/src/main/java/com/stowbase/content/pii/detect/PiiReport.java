package com.stowbase.content.pii.detect;

import com.stowbase.drive.resource.insight.PiiLevel;
import com.stowbase.drive.resource.insight.PiiType;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;

/**
 * 파일 하나의 탐지 결과 — 유형별 건수와 처음 찾은 쪽만. 찾은 값은 담지 않는다.
 *
 * @param firstPage HIGH 유형을 처음 찾은 쪽(없으면 아무 유형이나, 쪽을 모르면 null)
 */
public record PiiReport(Map<PiiType, Integer> counts, Integer firstPage) {

    public static final PiiReport EMPTY = new PiiReport(Map.of(), null);

    public PiiReport {
        counts = Collections.unmodifiableMap(counts.isEmpty() ? new EnumMap<>(PiiType.class) : new EnumMap<>(counts));
    }

    /**
     * @param lowThreshold LOW 유형 합계가 이만큼 이상이면 LOW(연락처 명단 등). 명함·서명 한 줄로는 걸리지 않게
     */
    public PiiLevel level(int lowThreshold) {
        if (counts.keySet().stream().anyMatch(t -> t.level() == PiiLevel.HIGH)) {
            return PiiLevel.HIGH;
        }
        int low = counts.entrySet().stream()
                .filter(e -> e.getKey().level() == PiiLevel.LOW)
                .mapToInt(Map.Entry::getValue)
                .sum();
        return low >= lowThreshold ? PiiLevel.LOW : PiiLevel.NONE;
    }
}
