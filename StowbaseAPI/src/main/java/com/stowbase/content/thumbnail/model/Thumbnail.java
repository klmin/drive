package com.stowbase.content.thumbnail.model;

/**
 * 썸네일 조회 결과.
 *
 * @param image READY 일 때만
 * @param etag  내용이 바뀌면 달라지는 값(따옴표 포함). READY 일 때만
 */
public record Thumbnail(ThumbnailStatus status, byte[] image, String etag) {

    public static final Thumbnail PENDING = new Thumbnail(ThumbnailStatus.PENDING, null, null);
    public static final Thumbnail UNAVAILABLE = new Thumbnail(ThumbnailStatus.UNAVAILABLE, null, null);

    public static Thumbnail ready(byte[] image, String etag) {
        return new Thumbnail(ThumbnailStatus.READY, image, etag);
    }
}
