package com.thinkfree.drive.global.observation;

import io.micrometer.common.KeyValue;
import io.micrometer.observation.Observation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.server.observation.ServerRequestObservationContext;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;

import static com.thinkfree.drive.global.observation.HttpRequestDetailObservationFilter.*;
import static org.assertj.core.api.Assertions.assertThat;

class HttpRequestDetailObservationFilterTest {

    private final HttpRequestDetailObservationFilter filter = new HttpRequestDetailObservationFilter();

    @Test
    @DisplayName("쿼리·요청/응답 크기·헤더를 span 값으로 붙인다")
    void addsRequestDetails() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/files");
        request.setQueryString("st=MY&ps=50&pfs=12");
        request.setContent(new byte[1234]);
        request.addHeader("User-Agent", "k6/1.3.0");
        request.setRemoteAddr("10.0.0.1");
        request.addHeader("X-Drive-Role", "USER");
        request.addHeader("Cookie", "SESSION=secret");
        request.addHeader("Authorization", "Bearer secret");
        MockHttpServletResponse response = new MockHttpServletResponse();
        response.setHeader("Content-Length", "5678");

        Map<String, String> values = map(request, response);

        assertThat(values)
                .containsEntry(QUERY_KEY, "st=MY&ps=50&pfs=12")
                .containsEntry(REQUEST_SIZE_KEY, "1234")
                .containsEntry(RESPONSE_SIZE_KEY, "5678")
                .containsEntry(USER_AGENT_KEY, "k6/1.3.0")
                .containsEntry(CLIENT_ADDRESS_KEY, "10.0.0.1")
                .containsEntry(DRIVE_ROLE_KEY, "USER");
        assertThat(values.values()).noneMatch(v -> v.contains("secret"));
    }

    @Test
    @DisplayName("없는 값은 붙이지 않는다")
    void skipsMissingValues() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/recent");
        request.setRemoteAddr(null);

        assertThat(map(request, new MockHttpServletResponse())).isEmpty();
    }

    @Test
    @DisplayName("HTTP 서버 요청이 아닌 관측은 건드리지 않는다")
    void ignoresOtherContexts() {
        Observation.Context context = new Observation.Context();

        filter.map(context);

        assertThat(context.getHighCardinalityKeyValues()).isEmpty();
    }

    @Test
    @DisplayName("민감 파라미터 값은 가리고 나머지와 원래 인코딩은 그대로 둔다")
    void masksSensitiveValues() {
        assertThat(maskQuery("t=abc&sk=%EB%B3%B4%EA%B3%A0%EC%84%9C&X-Amz-Signature=deadbeef&flag&ps="))
                .isEqualTo("t=***&sk=%EB%B3%B4%EA%B3%A0%EC%84%9C&X-Amz-Signature=***&flag&ps=");
    }

    @ParameterizedTest
    @ValueSource(strings = {"t", "T", "key", "code", "state", "ticket", "access_token", "id_token", "refresh_token",
            "client_secret", "password", "X-Amz-Credential", "x-amz-security-token", "apiKey", "api_key", "access%5Ftoken"})
    @DisplayName("토큰·키·서명 계열 이름은 민감으로 본다")
    void sensitiveNames(String name) {
        assertThat(isSensitive(name)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"st", "ps", "pfs", "sk", "dt", "sort", "cursor", "keyword"})
    @DisplayName("일반 조회 파라미터는 가리지 않는다")
    void normalNames(String name) {
        assertThat(isSensitive(name)).isFalse();
    }

    @Test
    @DisplayName("긴 쿼리는 잘라서 붙인다")
    void truncatesLongQuery() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/resources");
        request.setQueryString("sk=" + "a".repeat(MAX_QUERY_LENGTH * 2));

        String query = map(request, new MockHttpServletResponse()).get(QUERY_KEY);

        assertThat(query).hasSize(MAX_QUERY_LENGTH + 3).endsWith("...");
    }

    private Map<String, String> map(MockHttpServletRequest request, MockHttpServletResponse response) {
        ServerRequestObservationContext context = new ServerRequestObservationContext(request, response);
        filter.map(context);
        return StreamSupport.stream(context.getHighCardinalityKeyValues().spliterator(), false)
                .collect(Collectors.toMap(KeyValue::getKey, KeyValue::getValue));
    }
}
