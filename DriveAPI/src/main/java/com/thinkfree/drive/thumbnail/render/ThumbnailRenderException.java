package com.thinkfree.drive.thumbnail.render;

/** 이 내용으로는 썸네일을 만들 수 없다 — 다시 해도 같다. 메시지는 사유 코드 */
public class ThumbnailRenderException extends Exception {

    public ThumbnailRenderException(String reason) {
        super(reason);
    }

    public ThumbnailRenderException(String reason, Throwable cause) {
        super(reason, cause);
    }
}
