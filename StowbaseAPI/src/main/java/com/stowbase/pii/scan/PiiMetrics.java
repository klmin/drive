package com.thinkfree.drive.pii.scan;

import com.thinkfree.drive.pii.detect.PiiLevel;
import com.thinkfree.drive.pii.detect.PiiType;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import lombok.RequiredArgsConstructor;

import java.time.Duration;
import java.util.Map;

/** 검사 수·등급별(drive.pii.scan{level}), 유형별 찾은 건수(drive.pii.found{type}) */
@RequiredArgsConstructor
public class PiiMetrics {

    private final MeterRegistry registry;

    public void scanned(PiiLevel level, Map<PiiType, Integer> counts, Duration took) {
        Timer.builder("drive.pii.scan").description("민감정보 탐지 시간").tag("level", level.name()).register(registry).record(took);
        counts.forEach((type, n) -> Counter.builder("drive.pii.found").tag("type", type.name()).register(registry).increment(n));
    }
}
