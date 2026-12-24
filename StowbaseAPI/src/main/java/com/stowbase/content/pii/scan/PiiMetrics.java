package com.stowbase.content.pii.scan;

import com.stowbase.drive.resource.insight.PiiLevel;
import com.stowbase.drive.resource.insight.PiiType;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Duration;
import java.util.Map;
import lombok.RequiredArgsConstructor;

/** 검사 수·등급별(stowbase.pii.scan{level}), 유형별 찾은 건수(stowbase.pii.found{type}) */
@RequiredArgsConstructor
public class PiiMetrics {

    private final MeterRegistry registry;

    public void scanned(PiiLevel level, Map<PiiType, Integer> counts, Duration took) {
        Timer.builder("stowbase.pii.scan")
                .description("민감정보 탐지 시간")
                .tag("level", level.name())
                .register(registry)
                .record(took);
        counts.forEach((type, n) -> Counter.builder("stowbase.pii.found")
                .tag("type", type.name())
                .register(registry)
                .increment(n));
    }
}
