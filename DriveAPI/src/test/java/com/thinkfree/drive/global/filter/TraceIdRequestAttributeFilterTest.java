package com.thinkfree.drive.global.filter;

import io.micrometer.tracing.Span;
import io.micrometer.tracing.TraceContext;
import io.micrometer.tracing.Tracer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static com.thinkfree.drive.global.filter.TraceIdRequestAttributeFilter.TRACE_ID_ATTRIBUTE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TraceIdRequestAttributeFilterTest {

    @Test
    @DisplayName("현재 span 의 traceId 를 request attribute 로 두고 체인을 잇는다")
    void setsTraceId() throws Exception {
        Tracer tracer = mock(Tracer.class);
        Span span = mock(Span.class);
        TraceContext context = mock(TraceContext.class);
        when(tracer.currentSpan()).thenReturn(span);
        when(span.context()).thenReturn(context);
        when(context.traceId()).thenReturn("0af7651916cd43dd8448eb211c80319c");
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/recent");
        MockFilterChain chain = new MockFilterChain();

        new TraceIdRequestAttributeFilter(tracer).doFilter(request, new MockHttpServletResponse(), chain);

        assertThat(request.getAttribute(TRACE_ID_ATTRIBUTE)).isEqualTo("0af7651916cd43dd8448eb211c80319c");
        assertThat(chain.getRequest()).isSameAs(request);
    }

    @Test
    @DisplayName("span 이 없으면(트레이싱 꺼짐) attribute 를 두지 않는다")
    void noSpan() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/recent");
        MockFilterChain chain = new MockFilterChain();

        new TraceIdRequestAttributeFilter(Tracer.NOOP).doFilter(request, new MockHttpServletResponse(), chain);

        assertThat(request.getAttribute(TRACE_ID_ATTRIBUTE)).isNull();
        assertThat(chain.getRequest()).isSameAs(request);
    }
}
