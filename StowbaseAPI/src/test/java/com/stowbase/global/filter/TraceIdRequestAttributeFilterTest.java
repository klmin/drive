package com.stowbase.global.filter;

import static com.stowbase.global.filter.TraceIdRequestAttributeFilter.TRACE_ID_ATTRIBUTE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.stowbase.global.observation.HttpRequestDetailObservationFilter;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanContext;
import io.opentelemetry.api.trace.TraceFlags;
import io.opentelemetry.api.trace.TraceState;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class TraceIdRequestAttributeFilterTest {

    @Test
    @DisplayName("현재 span 의 traceId 를 request attribute 로 두고 체인을 잇는다")
    void setsTraceId() throws Exception {
        Span span = Span.wrap(SpanContext.create(
                "0af7651916cd43dd8448eb211c80319c",
                "b7ad6b7169203331",
                TraceFlags.getSampled(),
                TraceState.getDefault()));
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/recent");
        MockFilterChain chain = new MockFilterChain();

        new TraceIdRequestAttributeFilter(() -> span).doFilter(request, new MockHttpServletResponse(), chain);

        assertThat(request.getAttribute(TRACE_ID_ATTRIBUTE)).isEqualTo("0af7651916cd43dd8448eb211c80319c");
        assertThat(chain.getRequest()).isSameAs(request);
    }

    @Test
    @DisplayName("span 이 없으면(agent 없음) attribute 를 두지 않는다")
    void noSpan() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/recent");
        MockFilterChain chain = new MockFilterChain();

        new TraceIdRequestAttributeFilter().doFilter(request, new MockHttpServletResponse(), chain);

        assertThat(request.getAttribute(TRACE_ID_ATTRIBUTE)).isNull();
        assertThat(chain.getRequest()).isSameAs(request);
    }

    @Test
    @DisplayName("요청이 들어올 때 agent 요청 span 에 쿼리(토큰 마스킹)·헤더를 붙이고 span 을 request 에 둔다")
    void tagsRequestSpanAtStart() throws Exception {
        Span span = mock(Span.class, CALLS_REAL_METHODS);
        when(span.getSpanContext())
                .thenReturn(SpanContext.create(
                        "0af7651916cd43dd8448eb211c80319c",
                        "b7ad6b7169203331",
                        TraceFlags.getSampled(),
                        TraceState.getDefault()));
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/files/1/download");
        request.setQueryString("dt=secret-token&inline=true");
        request.addHeader("X-Stowbase-Role", "USER");

        new TraceIdRequestAttributeFilter(() -> span)
                .doFilter(request, new MockHttpServletResponse(), new MockFilterChain());

        verify(span).setAttribute(AttributeKey.stringKey("url.query"), "dt=***&inline=true");
        verify(span).setAttribute(AttributeKey.stringKey("http.request.header.x-stowbase-role"), "USER");
        assertThat(request.getAttribute(HttpRequestDetailObservationFilter.REQUEST_SPAN_ATTRIBUTE))
                .isSameAs(span);
    }

    @Test
    @DisplayName("span 이 없으면(agent 없음) 아무 값도 붙이지 않는다")
    void noSpanNoTags() throws Exception {
        Span span = mock(Span.class, CALLS_REAL_METHODS);
        when(span.getSpanContext()).thenReturn(SpanContext.getInvalid());
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/recent");
        request.setQueryString("dt=secret-token");

        new TraceIdRequestAttributeFilter(() -> span)
                .doFilter(request, new MockHttpServletResponse(), new MockFilterChain());

        verify(span, never()).setAttribute(any(AttributeKey.class), any());
        assertThat(request.getAttribute(HttpRequestDetailObservationFilter.REQUEST_SPAN_ATTRIBUTE))
                .isNull();
    }
}
