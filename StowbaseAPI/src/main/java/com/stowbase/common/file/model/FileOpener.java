package com.thinkfree.drive.common.file.model;

/**
 * 아직 열지 않은 파일 본문 — 연 쪽이 {@link FileData#content()} 를 닫는다.
 *
 * <p>스토리지(S3 GetObject)는 여는 순간부터 본문을 다 읽거나 끊을 때까지 연결 하나를 잡는다.
 * 그래서 다운로드는 요청 스레드에서 열지 않고 이 값만 넘겨, 본문을 보내는 스레드가 열고 닫는다({@code StreamingDownloads}).
 */
@FunctionalInterface
public interface FileOpener {

    /** @param range 읽을 구간. null 이면 전체 — 구간을 지원하지 않는 출처는 무시하고 전체를 열어도 된다({@link FileData#isPartial()}) */
    FileData open(FileRange range);
}
