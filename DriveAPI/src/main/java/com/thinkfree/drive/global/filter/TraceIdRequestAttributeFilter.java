package com.thinkfree.drive.global.filter;

import io.micrometer.tracing.Span;
import io.micrometer.tracing.Tracer;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * 현재 요청의 traceId 를 request attribute {@value #TRACE_ID_ATTRIBUTE} 에 둔다.
 * <p>
 * Tomcat 액세스 로그는 Micrometer 트레이스 컨텍스트를 모른다 — 패턴의 {@code %{traceId}r} 이 이 값을 찍어
 * 액세스 로그 한 줄에서 같은 요청의 Tempo 트레이스로 넘어갈 수 있게 한다.
 * HTTP 관측 필터(span 시작) 뒤, 다른 필터(테넌트 판별·업로드 상한 등에서 바로 응답하는 경우 포함) 앞에 둔다.
 * 트레이싱이 꺼져 있으면 span 이 없어 attribute 를 두지 않는다(로그에는 {@code -}).
 */
public class TraceIdRequestAttributeFilter extends OncePerRequestFilter {

    public static final String TRACE_ID_ATTRIBUTE = "traceId";

    private final Tracer tracer;

    public TraceIdRequestAttributeFilter(Tracer tracer) {
        this.tracer = tracer;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        Span span = tracer.currentSpan();
        if (span != null) {
            String traceId = span.context().traceId();
            if (traceId != null && !traceId.isEmpty()) {
                request.setAttribute(TRACE_ID_ATTRIBUTE, traceId);
            }
        }
        filterChain.doFilter(request, response);
    }
}
