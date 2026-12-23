package com.thinkfree.drive.global.config;

import com.thinkfree.drive.global.observation.HttpRequestDetailObservationFilter;
import com.thinkfree.drive.global.observation.OtelAgentSpanContext;
import io.micrometer.observation.ObservationPredicate;
import io.prometheus.metrics.tracer.common.SpanContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.server.observation.ServerRequestObservationContext;

/**
 * 관측 대상 조정. 메트릭은 Micrometer(Prometheus), 트레이스는 OpenTelemetry Java agent 가 만든다.
 * <p>
 * Alloy 가 15초마다 관리 포트의 {@code /actuator/prometheus} 를 가져가는데, 이 요청까지 관측하면
 * 요청 수 메트릭에 섞인다 — {@code /actuator} 요청은 관측하지 않는다(agent 트레이스 쪽은 관리 포트가 따로라 Alloy 가 걸러낸다).
 * (Spring Security 관측 지표는 application.yml {@code management.observations.enable.spring.security=false} 로 끈다)
 */
@Configuration(proxyBeanMethods = false)
public class ObservationConfig {

    private static final String ACTUATOR_PATH_PREFIX = "/actuator";

    @Bean
    ObservationPredicate skipActuatorRequestObservation() {
        return (name, context) -> {
            if (context instanceof ServerRequestObservationContext serverContext) {
                return !serverContext.getCarrier().getRequestURI().startsWith(ACTUATOR_PATH_PREFIX);
            }
            return true;
        };
    }

    /** HTTP 요청 span 에 쿼리(민감 값 마스킹)·요청/응답 크기·일부 헤더를 붙인다 — span 에만 남고 메트릭 태그는 늘지 않는다 */
    @Bean
    HttpRequestDetailObservationFilter httpRequestDetailObservationFilter() {
        return new HttpRequestDetailObservationFilter();
    }

    /**
     * Prometheus 히스토그램 exemplar(그래프 점 → Tempo)에 OpenTelemetry agent 의 현재 traceId 를 붙인다.
     * Spring Boot 는 이 타입 빈이 있으면 PrometheusMeterRegistry 에 넘긴다(Micrometer Tracing 이 없으니 Boot 기본 빈은 생기지 않는다)
     */
    @Bean
    SpanContext otelAgentSpanContext() {
        return new OtelAgentSpanContext();
    }
}
