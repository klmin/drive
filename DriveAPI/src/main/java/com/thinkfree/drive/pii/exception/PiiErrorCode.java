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
    SERVER_DISABLED(HttpStatus.CONFLICT, "PII_003", "이 서버에서는 민감정보 탐지를 사용하지 않습니다."),
    TENANT_DISABLED(HttpStatus.CONFLICT, "PII_004", "민감정보 탐지가 꺼져 있습니다. 먼저 탐지를 켜 주세요."),
    ;

    private final HttpStatus status;
    private final String errorCode;
    private final String message;
}
