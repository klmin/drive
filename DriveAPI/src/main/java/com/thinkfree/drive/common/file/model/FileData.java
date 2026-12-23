package com.thinkfree.drive.common.file.model;

import java.io.InputStream;

/**
 * 연 파일 본문.
 *
 * @param contentLength 이 본문의 길이 — 일부만 열었으면 그 구간의 길이
 * @param etag          내용이 바뀌면 달라지는 값(따옴표 포함). 모르면 null
 * @param contentRange  일부만 열었을 때의 위치({@code bytes 100-199/1000}). 전체면 null
 */
public record FileData(String contentType, InputStream content, long contentLength, String etag, String contentRange) {

    public FileData(String contentType, InputStream content, long contentLength) {
        this(contentType, content, contentLength, null, null);
    }

    public boolean isPartial() {
        return contentRange != null;
    }
}
