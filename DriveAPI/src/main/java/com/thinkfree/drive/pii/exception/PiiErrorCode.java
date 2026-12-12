package com.thinkfree.drive.pii.exception;

import com.thinkfree.drive.global.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum PiiErrorCode implements ErrorCode {
    SHARE_CONFIRM_REQUIRED(HttpStatus.CONFLICT, "PII_001", "민감정보가 든 파일을 회사 밖으로 공유하려고 합니다. 확인한 뒤 다시 요청해 주세요."),
    SHARE_BLOCKED(HttpStatus.FORBIDDEN, "PII_002", "민감정보가 든 파일은 회사 밖으로 공유할 수 없습니다."),
    ;

    private final HttpStatus status;
    private final String errorCode;
    private final String message;
}
