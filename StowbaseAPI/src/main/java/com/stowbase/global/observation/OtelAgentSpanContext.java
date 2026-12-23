package com.thinkfree.drive.global.observation;

import io.opentelemetry.api.trace.Span;
import io.prometheus.metrics.tracer.common.SpanContext;

/**
 * Prometheus 메트릭의 exemplar(그래프 점 → Tempo 트레이스)에 지금 요청의 traceId 를 알려준다.
 * <p>
 * 트레이스는 OpenTelemetry Java agent 가 만들고 Micrometer 는 그 트레이스를 모른다. Spring Boot 는 이 타입의 빈이 있으면
 * {@code PrometheusMeterRegistry} 가 히스토그램을 기록할 때 이 빈에 현재 span 을 묻는다 — agent 의 현재 span 을 돌려준다.
 * agent 없이 띄우면 {@link Span#current()} 가 빈 span 이라 exemplar 를 붙이지 않는다.
 */
public class OtelAgentSpanContext implements SpanContext {

    @Override
    public String getCurrentTraceId() {
        io.opentelemetry.api.trace.SpanContext context = Span.current().getSpanContext();
        return context.isValid() ? context.getTraceId() : null;
    }

    @Override
    public String getCurrentSpanId() {
        io.opentelemetry.api.trace.SpanContext context = Span.current().getSpanContext();
        return context.isValid() ? context.getSpanId() : null;
    }

    @Override
    public boolean isCurrentSpanSampled() {
        return Span.current().getSpanContext().isSampled();
    }

    @Override
    public void markCurrentSpanAsExemplar() {
        // 표시만 하는 기능 — Tempo 쪽에서 쓰지 않는다
    }
}
