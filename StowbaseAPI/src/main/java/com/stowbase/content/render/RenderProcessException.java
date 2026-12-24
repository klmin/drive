package com.stowbase.content.render;

/** 만드는 프로세스가 비정상으로 끝났다 — 파일 탓인지 서버 탓인지 알 수 없다 */
public class RenderProcessException extends RuntimeException {

    public RenderProcessException(int exitCode) {
        super("render process exited with " + exitCode);
    }
}
