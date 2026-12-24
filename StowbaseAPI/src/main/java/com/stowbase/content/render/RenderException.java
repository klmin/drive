package com.stowbase.content.render;

/** 이 내용으로는 그림을 만들 수 없다 — 다시 해도 같다. 메시지는 사유 코드 */
public class RenderException extends Exception {

    static final String TOO_MANY_PIXELS = "TOO_MANY_PIXELS";

    public RenderException(String reason) {
        super(reason);
    }

    public RenderException(String reason, Throwable cause) {
        super(reason, cause);
    }
}
