package com.thinkfree.drive.application.file.info;

import com.thinkfree.drive.common.file.model.FileOpener;

/**
 * 단일 파일 스트림의 전송 중립 표현 — 판단(권한·악성코드·감사)을 마친 파일 이름과 아직 열지 않은 본문.
 * 본문은 어댑터가 응답을 보내는 스레드에서 연다(StreamingDownloads) — 타입·길이도 그때 연 응답으로 정한다.
 */
public record FileStreamInfo(String fileName, FileOpener opener) {}
