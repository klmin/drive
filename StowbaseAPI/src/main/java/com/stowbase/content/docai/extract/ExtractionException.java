package com.stowbase.content.docai.extract;

import lombok.Getter;

/**
 * 파일 자체 때문에 추출할 수 없음(재시도해도 같다) — 상태 FAILED 로 남기고 메시지는 소비한다.
 * 스토리지 장애처럼 다시 하면 될 수 있는 실패는 이 예외가 아니라 그대로 던져 컨슈머 재시도 → DLQ 로 간다.
 */
@Getter
public class ExtractionException extends Exception {

    public enum Reason {
        TIMEOUT,
        PARSE_ERROR,
        ENCRYPTED
    }

    private final Reason reason;

    public ExtractionException(Reason reason, String message, Throwable cause) {
        super(message, cause);
        this.reason = reason;
    }

    public String failReason() {
        String detail = getMessage();
        return detail == null ? reason.name() : reason.name() + ": " + detail;
    }
}
