package com.thinkfree.drive.docai.exception;

import com.thinkfree.drive.global.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum DocumentAiErrorCode implements ErrorCode {
    DISABLED(HttpStatus.SERVICE_UNAVAILABLE, "DOCUMENT_AI_001", "문서 AI 기능이 서버에서 꺼져 있습니다."),
    TENANT_DISABLED(HttpStatus.FORBIDDEN, "DOCUMENT_AI_002", "이 테넌트는 문서 AI 기능을 사용하지 않습니다."),
    ;

    private final HttpStatus status;
    private final String errorCode;
    private final String message;
}
