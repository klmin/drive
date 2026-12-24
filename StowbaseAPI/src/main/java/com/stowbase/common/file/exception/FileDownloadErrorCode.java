package com.stowbase.common.file.exception;

import com.stowbase.common.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum FileDownloadErrorCode implements ErrorCode {
    FILE_STREAM_TRANSFER_FAILED(HttpStatus.INTERNAL_SERVER_ERROR, "RESOURCE_UTIL_001", "파일 스트림 전송에 실패했습니다.");

    private final HttpStatus status;
    private final String errorCode;
    private final String message;
}
