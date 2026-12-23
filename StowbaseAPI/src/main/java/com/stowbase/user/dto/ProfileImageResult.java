package com.thinkfree.drive.user.dto;

import com.thinkfree.drive.common.file.model.FileOpener;

/**
 * 프로필 이미지 다운로드 결과 — 전송 중립(파일 이름·아직 열지 않은 본문).
 * 본문은 어댑터(UserController)가 응답을 보내는 스레드에서 연다(StreamingDownloads) — 타입·길이도 그때 정한다.
 * {@link #empty()} = 보여줄 이미지 없음.
 */
public record ProfileImageResult(String fileName, FileOpener opener) {
    public static ProfileImageResult empty() {
        return new ProfileImageResult(null, null);
    }

    public boolean isEmpty() {
        return fileName == null;
    }
}
