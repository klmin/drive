package com.stowbase.drive.adapter.in.web.file.util;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;

class IntellectRequestUtilTest {

    @ParameterizedTest(name = "[{index}] {0} -> {1}")
    @DisplayName("Referer 경로가 /intellect 인 경우만 인텔릭트 요청으로 판별")
    @CsvSource(
            nullValues = "NULL",
            value = {
                "https://stowbase.example.com/intellect?rs=1&ss=2&mode=ro, true",
                "https://stowbase.example.com/intellect/?rs=1&ss=2, true",
                "https://stowbase.example.com/intellect, true",
                "https://stowbase.example.com/drive/?pfs=10, false",
                "https://stowbase.example.com/intellectual, false",
                "https://stowbase.example.com/, false",
                "https://stowbase.example.com, false",
                "not a uri with spaces, false",
                "'', false",
                "NULL, false"
            })
    void isFromIntellect(String referer, boolean expected) {
        var request = new MockHttpServletRequest();
        if (referer != null) {
            request.addHeader(HttpHeaders.REFERER, referer);
        }

        assertThat(IntellectRequestUtil.isFromIntellect(request)).isEqualTo(expected);
    }
}
