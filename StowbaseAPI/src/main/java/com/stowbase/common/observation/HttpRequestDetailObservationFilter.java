package com.stowbase.common.observation;

import io.micrometer.common.KeyValue;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationFilter;
import io.opentelemetry.api.trace.Span;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.function.BiConsumer;
import org.springframework.http.HttpHeaders;
import org.springframework.http.server.observation.ServerRequestObservationContext;

/**
 * HTTP 요청 트레이스 span 에 쿼리스트링·요청/응답 크기·클라이언트 IP·일부 헤더를 붙인다.
 * <p>
 * Spring 기본 관측은 {@code http.url} 에 경로만 남기고 쿼리·크기·헤더는 버려서, 느린 요청 트레이스를 열어도
 * 어떤 파라미터로 몇 바이트를 주고받았는지 알 수 없다.
 * <ul>
 *   <li>높은 카디널리티 값이라 span 에만 남는다 — {@code http_server_requests} 메트릭 시계열은 늘지 않는다.</li>
 *   <li>쿼리의 토큰·티켓·진입 키·OAuth code/state·서명 값은 가린다({@link SensitiveParameterMasker}).</li>
 *   <li>Cookie·Authorization·Referer(쿼리에 토큰이 실릴 수 있다)는 남기지 않는다.</li>
 * </ul>
 * 트레이스는 OpenTelemetry Java agent 가 만든다 — 요청 쪽 값은 요청이 들어올 때 {@link #tagRequestSpan} 으로 agent 의 요청 span 에,
 * 응답 크기는 관측이 끝날 때({@link #map}) 붙인다.
 */
public class HttpRequestDetailObservationFilter implements ObservationFilter {

    static final String QUERY_KEY = "url.query";
    static final String REQUEST_SIZE_KEY = "http.request.body.size";
    static final String RESPONSE_SIZE_KEY = "http.response.body.size";
    static final String USER_AGENT_KEY = "user_agent.original";
    static final String CLIENT_ADDRESS_KEY = "client.address";
    static final String STOWBASE_ROLE_KEY = "http.request.header.x-stowbase-role";

    /** agent 의 요청 span 을 request 에 둘 때 쓰는 attribute 이름 — {@link #tagRequestSpan} 이 둔다 */
    public static final String REQUEST_SPAN_ATTRIBUTE = HttpRequestDetailObservationFilter.class.getName() + ".span";

    static final int MAX_QUERY_LENGTH = 1024;
    static final int MAX_HEADER_LENGTH = 256;

    private static final String STOWBASE_ROLE_HEADER = "X-Stowbase-Role";

    @Override
    public Observation.Context map(Observation.Context context) {
        if (!(context instanceof ServerRequestObservationContext serverContext)) {
            return context;
        }
        HttpServletRequest request = serverContext.getCarrier();
        BiConsumer<String, String> addToContext =
                (key, value) -> serverContext.addHighCardinalityKeyValue(KeyValue.of(key, value));
        addRequestDetails(request, addToContext);

        HttpServletResponse response = serverContext.getResponse();
        String responseSize = response != null ? response.getHeader(HttpHeaders.CONTENT_LENGTH) : null;
        if (responseSize != null) {
            addToContext.accept(RESPONSE_SIZE_KEY, responseSize);
            // 동기 요청이면 agent 의 요청 span 이 아직 열려 있다. 비동기(다운로드 스트리밍 등)로 끝나 span 이 먼저 닫혔으면 무시된다
            if (request.getAttribute(REQUEST_SPAN_ATTRIBUTE) instanceof Span span) {
                span.setAttribute(RESPONSE_SIZE_KEY, responseSize);
            }
        }
        return context;
    }

    /**
     * OpenTelemetry agent 가 연 요청 span 에 쿼리(마스킹)·요청 크기·클라이언트 IP·일부 헤더를 붙이고, span 을 request 에 둔다.
     * <p>
     * 요청 처리 맨 앞({@code TraceIdRequestAttributeFilter})에서 부른다. 관측이 끝나는 시점({@link #map})은 비동기 요청이면
     * 다른 스레드라 현재 span 이 요청 span 이 아니다 — 그래서 요청 쪽 값은 시작할 때 붙인다.
     * agent 도 {@code url.query}·{@code client.address}·{@code user_agent.original} 을 넣는데, 같은 키로 덮어써서
     * 쿼리 토큰을 가린 값·X-Forwarded-For 가 아닌 remoteAddr 가 남게 한다. agent 없이 띄우면(span 이 비어 있으면) 아무것도 하지 않는다.
     */
    public static void tagRequestSpan(HttpServletRequest request, Span span) {
        if (!span.getSpanContext().isValid()) {
            return;
        }
        request.setAttribute(REQUEST_SPAN_ATTRIBUTE, span);
        addRequestDetails(request, span::setAttribute);
    }

    private static void addRequestDetails(HttpServletRequest request, BiConsumer<String, String> add) {
        String query = request.getQueryString();
        if (query != null && !query.isEmpty()) {
            add.accept(QUERY_KEY, truncate(SensitiveParameterMasker.mask(query), MAX_QUERY_LENGTH));
        }
        long requestSize = request.getContentLengthLong();
        if (requestSize >= 0) {
            add.accept(REQUEST_SIZE_KEY, Long.toString(requestSize));
        }
        addHeader(request, HttpHeaders.USER_AGENT, USER_AGENT_KEY, add);
        // X-Forwarded-For 헤더가 아니라 remoteAddr — 신뢰 프록시에서 온 요청이면 RemoteIpValve(request.header.forwarded.strategy:
        // web-server)가
        // 헤더를 소비하고 실제 클라이언트 IP 로 바꿔 둔다. 헤더를 그대로 남기면 위조 값이 섞인다
        String clientAddress = request.getRemoteAddr();
        if (clientAddress != null && !clientAddress.isEmpty()) {
            add.accept(CLIENT_ADDRESS_KEY, clientAddress);
        }
        addHeader(request, STOWBASE_ROLE_HEADER, STOWBASE_ROLE_KEY, add);
    }

    private static void addHeader(
            HttpServletRequest request, String header, String key, BiConsumer<String, String> add) {
        String value = request.getHeader(header);
        if (value != null && !value.isEmpty()) {
            add.accept(key, truncate(value, MAX_HEADER_LENGTH));
        }
    }

    private static String truncate(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max) + "...";
    }
}
