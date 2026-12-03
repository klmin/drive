package com.thinkfree.drive.global.observation;

import io.micrometer.common.KeyValue;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.server.observation.ServerRequestObservationContext;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * HTTP 요청 트레이스 span 에 쿼리스트링·요청/응답 크기·클라이언트 IP·일부 헤더를 붙인다.
 * <p>
 * Spring 기본 관측은 {@code http.url} 에 경로만 남기고 쿼리·크기·헤더는 버려서, 느린 요청 트레이스를 열어도
 * 어떤 파라미터로 몇 바이트를 주고받았는지 알 수 없다. 관측이 끝날 때(응답 헤더가 정해진 뒤) 값을 읽어 붙인다.
 * <ul>
 *   <li>높은 카디널리티 값이라 span 에만 남는다 — {@code http_server_requests} 메트릭 시계열은 늘지 않는다.</li>
 *   <li>쿼리의 토큰·티켓·진입 키·OAuth code/state·서명 값은 {@value #MASK} 로 가린다(공유 링크 {@code t}, 다운로드 토큰 {@code dt},
 *       슈퍼관리자 진입 {@code key}, WebOffice {@code ticket}, presigned {@code X-Amz-*} 등).</li>
 *   <li>Cookie·Authorization·Referer(쿼리에 토큰이 실릴 수 있다)는 남기지 않는다.</li>
 * </ul>
 */
public class HttpRequestDetailObservationFilter implements ObservationFilter {

    static final String QUERY_KEY = "url.query";
    static final String REQUEST_SIZE_KEY = "http.request.body.size";
    static final String RESPONSE_SIZE_KEY = "http.response.body.size";
    static final String USER_AGENT_KEY = "user_agent.original";
    static final String CLIENT_ADDRESS_KEY = "client.address";
    static final String DRIVE_ROLE_KEY = "http.request.header.x-drive-role";

    static final String MASK = "***";
    static final int MAX_QUERY_LENGTH = 1024;
    static final int MAX_HEADER_LENGTH = 256;

    private static final String DRIVE_ROLE_HEADER = "X-Drive-Role";

    /** 이름이 정확히 같으면 가린다(소문자 비교) */
    private static final Set<String> SENSITIVE_NAMES = Set.of(
            "t", "dt", "key", "code", "state", "ticket", "sig", "otp", "session_state");

    /** 이름에 들어 있으면 가린다(소문자 비교) — access_token, id_token, client_secret, x-amz-signature, x-amz-credential 등 */
    private static final List<String> SENSITIVE_PARTS = List.of(
            "token", "secret", "password", "passwd", "signature", "credential", "apikey", "api_key", "x-amz-");

    @Override
    public Observation.Context map(Observation.Context context) {
        if (!(context instanceof ServerRequestObservationContext serverContext)) {
            return context;
        }
        HttpServletRequest request = serverContext.getCarrier();

        String query = request.getQueryString();
        if (query != null && !query.isEmpty()) {
            add(serverContext, QUERY_KEY, truncate(maskQuery(query), MAX_QUERY_LENGTH));
        }
        long requestSize = request.getContentLengthLong();
        if (requestSize >= 0) {
            add(serverContext, REQUEST_SIZE_KEY, Long.toString(requestSize));
        }
        HttpServletResponse response = serverContext.getResponse();
        if (response != null) {
            String responseSize = response.getHeader(HttpHeaders.CONTENT_LENGTH);
            if (responseSize != null) {
                add(serverContext, RESPONSE_SIZE_KEY, responseSize);
            }
        }
        addHeader(serverContext, request, HttpHeaders.USER_AGENT, USER_AGENT_KEY);
        // X-Forwarded-For 헤더가 아니라 remoteAddr — 신뢰 프록시에서 온 요청이면 RemoteIpValve(forward-headers-strategy: native)가
        // 헤더를 소비하고 실제 클라이언트 IP 로 바꿔 둔다. 헤더를 그대로 남기면 위조 값이 섞인다
        String clientAddress = request.getRemoteAddr();
        if (clientAddress != null && !clientAddress.isEmpty()) {
            add(serverContext, CLIENT_ADDRESS_KEY, clientAddress);
        }
        addHeader(serverContext, request, DRIVE_ROLE_HEADER, DRIVE_ROLE_KEY);
        return context;
    }

    /** {@code a=1&t=abc} → {@code a=1&t=***}. 원래 인코딩은 그대로 두고 값만 바꾼다 */
    static String maskQuery(String query) {
        StringBuilder masked = new StringBuilder(query.length());
        for (String pair : query.split("&", -1)) {
            if (!masked.isEmpty()) {
                masked.append('&');
            }
            int eq = pair.indexOf('=');
            if (eq < 0) {
                masked.append(pair);
                continue;
            }
            String name = pair.substring(0, eq);
            masked.append(name).append('=').append(isSensitive(name) ? MASK : pair.substring(eq + 1));
        }
        return masked.toString();
    }

    static boolean isSensitive(String rawName) {
        String name = decode(rawName).toLowerCase(Locale.ROOT);
        if (SENSITIVE_NAMES.contains(name)) {
            return true;
        }
        for (String part : SENSITIVE_PARTS) {
            if (name.contains(part)) {
                return true;
            }
        }
        return false;
    }

    private static String decode(String value) {
        try {
            return URLDecoder.decode(value, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return value;
        }
    }

    private static void addHeader(ServerRequestObservationContext context, HttpServletRequest request,
                                  String header, String key) {
        String value = request.getHeader(header);
        if (value != null && !value.isEmpty()) {
            add(context, key, truncate(value, MAX_HEADER_LENGTH));
        }
    }

    private static void add(ServerRequestObservationContext context, String key, String value) {
        context.addHighCardinalityKeyValue(KeyValue.of(key, value));
    }

    private static String truncate(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max) + "...";
    }
}
