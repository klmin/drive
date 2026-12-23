package com.stowbase.common.response;

import jakarta.servlet.http.HttpServletResponse;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/** 다운로드로 시작한 응답을 오류 JSON 으로 바꿀 때의 헤더 정리 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class EntityHeaders {

    /** 다운로드 응답에서 본문을 설명하는 헤더 — 오류 JSON 에 남으면 길이·형식이 어긋나거나 오류가 파일로 저장된다 */
    private static final Set<String> ENTITY_HEADERS = Set.of(
            "content-length",
            "content-type",
            "content-disposition",
            "content-range",
            "content-encoding",
            "accept-ranges",
            "etag",
            "last-modified");

    /**
     * 커밋 전이면 본문을 설명하는 헤더만 빼고 나머지(CORS 등 필터가 단 헤더)는 되살린다.
     * 그대로 두면 오류 JSON 보다 큰 Content-Length 때문에 클라이언트가 오지 않을 바이트를 기다리거나, 작은 값이면 JSON 이 잘린다.
     */
    public static void clear(HttpServletResponse response) {
        if (response.isCommitted()) {
            return;
        }
        Map<String, List<String>> kept = new LinkedHashMap<>();
        for (String name : response.getHeaderNames()) {
            if (!ENTITY_HEADERS.contains(name.toLowerCase(Locale.ROOT))) {
                kept.putIfAbsent(name, List.copyOf(response.getHeaders(name)));
            }
        }
        response.reset();
        kept.forEach((name, values) -> values.forEach(value -> response.addHeader(name, value)));
    }
}
