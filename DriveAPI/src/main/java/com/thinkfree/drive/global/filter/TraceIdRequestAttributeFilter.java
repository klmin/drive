package com.thinkfree.drive.global.filter;

import com.thinkfree.drive.global.observation.HttpRequestDetailObservationFilter;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanContext;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.function.Supplier;

/**
 * 현재 요청의 traceId 를 request attribute {@value #TRACE_ID_ATTRIBUTE} 에 둔다.
 * <p>
 * Tomcat 액세스 로그는 트레이스 컨텍스트를 모른다 — 패턴의 {@code %{traceId}r} 이 이 값을 찍어
 * 액세스 로그 한 줄에서 같은 요청의 Tempo 트레이스로 넘어갈 수 있게 한다.
 * 요청 span 은 OpenTelemetry Java agent 가 Tomcat 에 들어오는 순간 연다 — 이 필터에서는 이미 현재 span 이다.
 * 다른 필터(테넌트 판별·업로드 상한 등에서 바로 응답하는 경우 포함) 앞에 둔다.
 * agent 없이 띄우면 현재 span 이 비어 있어 attribute 를 두지 않는다(로그에는 {@code -}).
 */
public class TraceIdRequestAttributeFilter extends OncePerRequestFilter {

    public static final String TRACE_ID_ATTRIBUTE = "traceId";

    private final Supplier<Span> currentSpan;

    public TraceIdRequestAttributeFilter() {
        this(Span::current);
    }

    TraceIdRequestAttributeFilter(Supplier<Span> currentSpan) {
        this.currentSpan = currentSpan;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        Span span = currentSpan.get();
        SpanContext context = span.getSpanContext();
        if (context.isValid()) {
            request.setAttribute(TRACE_ID_ATTRIBUTE, context.getTraceId());
            // 요청 span 이 확실히 현재 span 인 이 시점에 쿼리(마스킹)·헤더 등을 붙인다 — 비동기 요청은 끝날 때 다른 스레드다
            HttpRequestDetailObservationFilter.tagRequestSpan(request, span);
        }
        filterChain.doFilter(request, response);
    }
}
