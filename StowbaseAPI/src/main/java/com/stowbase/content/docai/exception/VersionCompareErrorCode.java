package com.stowbase.content.docai.exception;

import com.stowbase.common.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum VersionCompareErrorCode implements ErrorCode {
    BUSY(HttpStatus.TOO_MANY_REQUESTS, "VERSION_COMPARE_001", "다른 비교가 진행 중입니다. 잠시 뒤 다시 시도해 주세요.");

    private final HttpStatus status;
    private final String errorCode;
    private final String message;
}
