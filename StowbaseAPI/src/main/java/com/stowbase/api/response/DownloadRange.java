package com.thinkfree.drive.api.response;

import com.thinkfree.drive.common.file.model.FileRange;
import com.thinkfree.drive.common.file.model.FileRange.OnMismatch;
import jakarta.servlet.http.HttpServletRequest;
import java.util.regex.Pattern;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;

/**
 * 요청 헤더 → {@link FileRange}(RFC 9110 §13·14). null 이면 전체를 보낸다 — 서버는 Range 를 무시해도 되므로
 * 형식이 틀렸거나 지원하지 않는 요청(여러 구간)은 거절하지 않고 200 으로 답한다.
 * <ul>
 *   <li>If-Range(크롬 등): ETag 가 같으면 이어서, 다르면 전체. 날짜·약한 ETag 는 같은지 확신할 수 없어 전체</li>
 *   <li>If-Match(파이어폭스): ETag 가 다르면 412. ETag 하나만 본다({@code *}·여러 개는 무시)</li>
 * </ul>
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class DownloadRange {

    /** 자릿수 제한 = long 범위 안 */
    private static final Pattern SINGLE_RANGE = Pattern.compile("bytes=(?:(\\d{1,18})-(\\d{1,18})?|-\\d{1,18})");

    private static final Pattern STRONG_ETAG = Pattern.compile("\"[\\x21\\x23-\\x7E]*\"");

    static FileRange from(HttpServletRequest request) {
        String range = request.getHeader(HttpHeaders.RANGE);
        if (range == null || !HttpMethod.GET.matches(request.getMethod()) || !isSingleRange(range)) {
            return null;
        }
        String ifRange = request.getHeader(HttpHeaders.IF_RANGE);
        if (ifRange != null) {
            return isStrongEtag(ifRange) ? new FileRange(range, ifRange, OnMismatch.SEND_FULL) : null;
        }
        String ifMatch = request.getHeader(HttpHeaders.IF_MATCH);
        return isStrongEtag(ifMatch) ? new FileRange(range, ifMatch, OnMismatch.REJECT) : FileRange.of(range);
    }

    private static boolean isSingleRange(String range) {
        var matcher = SINGLE_RANGE.matcher(range);
        return matcher.matches()
                && (matcher.group(2) == null || Long.parseLong(matcher.group(1)) <= Long.parseLong(matcher.group(2)));
    }

    private static boolean isStrongEtag(String value) {
        return value != null && STRONG_ETAG.matcher(value).matches();
    }
}
