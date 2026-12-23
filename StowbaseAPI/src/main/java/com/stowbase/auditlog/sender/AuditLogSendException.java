package com.thinkfree.drive.auditlog.sender;

// AuditLogSender.send 가 실패했을 때 던지는 예외. 호출자(AuditLogAspect·ImmediateAuditLogRecorder)가 잡아서 로깅만 하고
// 삼킨다 - 따로 보내는 기록의 실패가 원본 비즈니스 로직 흐름에 영향을 주면 안 되기 때문.
public class AuditLogSendException extends RuntimeException {

    public AuditLogSendException(String message, Throwable cause) {
        super(message, cause);
    }
}
