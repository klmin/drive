package com.stowbase.common.exception;

import org.springframework.http.HttpStatus;

public interface ErrorCode {
    HttpStatus getStatus();

    String getErrorCode();

    String getMessage();

    /** 다시 하면 달라질 수 있는 오류인지 — 결과가 정해진 오류는 false(재시도마다 부수 효과가 쌓이는 것 포함, 예: 용량 초과 알림) */
    default boolean isRetryable() {
        return true;
    }
}
