package com.stowbase.content.pii.measure;

import static org.assertj.core.api.Assertions.assertThat;

import com.stowbase.content.pii.detect.PiiDetector;
import com.stowbase.content.pii.detect.TextSegment;
import com.stowbase.content.pii.measure.PiiCorpus.Expect;
import com.stowbase.content.pii.measure.PiiCorpus.Scenario;
import java.util.List;
import java.util.Random;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

/**
 * 측정 말뭉치의 회귀 기준 — 규칙을 고치다 재현율이 떨어지거나 함정이 다시 잡히면 실패한다.
 * 전체 측정({@link PiiDetectionMeasurement})보다 작은 표본(시나리오마다 {@value #SAMPLES})으로 평소 테스트에서 돈다.
 */
class PiiCorpusRegressionTest {

    private static final int SAMPLES = 500;

    private final PiiDetector detector = PiiDetector.standard();

    @TestFactory
    Stream<DynamicTest> corpus() {
        return PiiCorpus.scenarios().stream()
                .filter(s -> s.expect() != Expect.MISS_BY_DESIGN)
                .map(s -> DynamicTest.dynamicTest(s.name(), () -> check(s)));
    }

    private void check(Scenario s) {
        Random r = new Random(7L ^ s.name().hashCode());
        int hit = 0;
        for (int i = 0; i < SAMPLES; i++) {
            var counts = detector.detect(List.of(new TextSegment(
                            0, PiiCorpus.inSentence(r, s.generator().apply(r)), 1)))
                    .counts();
            if (s.expect() == Expect.TRAP ? !counts.isEmpty() : counts.containsKey(s.type())) {
                hit++;
            }
        }
        double rate = (double) hit / SAMPLES;
        if (s.expect() == Expect.DETECT) {
            assertThat(rate).as("재현율").isGreaterThanOrEqualTo(0.99);
        } else {
            assertThat(rate).as("오탐 비율").isLessThanOrEqualTo(s.tolerance());
        }
    }
}
