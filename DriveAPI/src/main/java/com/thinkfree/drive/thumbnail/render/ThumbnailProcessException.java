package com.thinkfree.drive.thumbnail.render;

/** 만드는 프로세스가 비정상으로 끝났다 — 파일 탓인지 서버 탓인지 알 수 없어 몇 번만 다시 시도한다 */
public class ThumbnailProcessException extends RuntimeException {

    public ThumbnailProcessException(int exitCode) {
        super("thumbnail process exited with " + exitCode);
    }
}
