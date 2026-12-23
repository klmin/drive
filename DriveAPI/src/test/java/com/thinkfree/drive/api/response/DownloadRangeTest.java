package com.thinkfree.drive.api.response;

import static org.assertj.core.api.Assertions.assertThat;

import com.thinkfree.drive.common.file.model.FileRange;
import com.thinkfree.drive.common.file.model.FileRange.OnMismatch;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;

@DisplayName("DownloadRange — 이어받기 요청 헤더 해석")
class DownloadRangeTest {

    private static final String ETAG = "\"5d41402abc4b2a76b9719d911017c592-3\"";

    private final MockHttpServletRequest request = new MockHttpServletRequest("GET", "/download");

    @ParameterizedTest
    @ValueSource(strings = {"bytes=0-", "bytes=100-199", "bytes=5-5", "bytes=-500"})
    @DisplayName("구간 하나는 그대로 넘긴다")
    void singleRange(String range) {
        request.addHeader("Range", range);

        assertThat(DownloadRange.from(request)).isEqualTo(FileRange.of(range));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "bytes=0-1,5-6",
                "bytes=9-1",
                "bytes=-",
                "bytes=a-b",
                "items=0-1",
                "bytes=99999999999999999999-",
                "bytes=0-\r\nx: y"
            })
    @DisplayName("여러 구간·틀린 형식은 무시한다(전체 200)")
    void unsupportedRangeIsIgnored(String range) {
        request.addHeader("Range", range);

        assertThat(DownloadRange.from(request)).isNull();
    }

    @Test
    @DisplayName("Range 가 없거나 GET 이 아니면 전체")
    void noRangeOrNotGet() {
        assertThat(DownloadRange.from(request)).isNull();
        request.setMethod("HEAD");
        request.addHeader("Range", "bytes=0-");
        assertThat(DownloadRange.from(request)).isNull();
    }

    @Test
    @DisplayName("If-Range 의 ETag 는 다르면 전체를 보내는 조건이 된다")
    void ifRange() {
        request.addHeader("Range", "bytes=10-");
        request.addHeader("If-Range", ETAG);

        assertThat(DownloadRange.from(request)).isEqualTo(new FileRange("bytes=10-", ETAG, OnMismatch.SEND_FULL));
    }

    @ParameterizedTest
    @ValueSource(strings = {"W/\"abc\"", "Wed, 21 Oct 2026 07:28:00 GMT", "abc"})
    @DisplayName("If-Range 가 날짜·약한 ETag 면 같은 파일인지 알 수 없어 전체")
    void weakIfRange(String ifRange) {
        request.addHeader("Range", "bytes=10-");
        request.addHeader("If-Range", ifRange);

        assertThat(DownloadRange.from(request)).isNull();
    }

    @Test
    @DisplayName("If-Match 의 ETag 는 다르면 거절하는 조건이 된다")
    void ifMatch() {
        request.addHeader("Range", "bytes=10-");
        request.addHeader("If-Match", ETAG);

        assertThat(DownloadRange.from(request)).isEqualTo(new FileRange("bytes=10-", ETAG, OnMismatch.REJECT));
    }
}
