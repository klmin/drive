package com.thinkfree.drive.common.file.model;

/**
 * 파일의 일부만 읽는 요청(다운로드 이어받기) — 구간 하나와, 받던 파일이 그대로인지 확인할 ETag.
 *
 * @param spec       HTTP Range 값 그대로(예: {@code bytes=100-}, {@code bytes=0-99}, {@code bytes=-50})
 * @param etag       받던 파일의 ETag(따옴표 포함). null 이면 확인하지 않는다
 * @param onMismatch ETag 가 달라졌을 때(내용이 바뀜) 할 일
 */
public record FileRange(String spec, String etag, OnMismatch onMismatch) {

    public enum OnMismatch {
        /** 처음부터 전체를 보낸다(If-Range) */
        SEND_FULL,
        /** 거절한다(If-Match → 412) */
        REJECT
    }

    public static FileRange of(String spec) {
        return new FileRange(spec, null, OnMismatch.SEND_FULL);
    }
}
