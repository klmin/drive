package com.thinkfree.drive.auditlog.recorder;

import com.thinkfree.drive.auditlog.context.AuditLogContext;
import com.thinkfree.drive.auditlog.payload.AuditLogPayload;
import com.thinkfree.drive.auditlog.payload.AuditLogPayloads;
import com.thinkfree.drive.auditlog.sender.AuditLogSender;
import com.thinkfree.drive.auditlog.validator.AuditLogPayloadValidator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * {@code @AuditLog} 범위 밖에서 일어나는 이벤트를 바로 보낸다 — ThreadLocal 에 쌓지 않고, 커밋을 기다리지 않는다.
 * <ul>
 *   <li>요청 경로가 제각각이라 {@code @AuditLog} 가 없을 수 있는 이벤트(예: 악성코드 차단 — 웹오피스·외부 스토리지 경로 포함)</li>
 *   <li>요청이 없는 비동기 처리(예: 컨슈머의 악성코드 탐지) — 접근 경로는 SYSTEM 으로 판정된다</li>
 * </ul>
 * 결과는 {@link AuditLogContext#getOutcomeStatus()} 로 정한다(없으면 SUCCESS). Aspect 와 같이 실패를 삼킨다 — 감사 기록이 업무를 막지 않는다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ImmediateAuditLogRecorder {

    private final AuditLogPayloadValidator validator;
    private final AuditLogSender sender;

    public void record(List<AuditLogContext> contexts) {
        if (contexts.isEmpty()) {
            return;
        }
        try {
            List<AuditLogPayload> payloads = contexts.stream().map(c -> AuditLogPayloads.of(c.getEventName(), c, true)).toList();
            payloads.forEach(validator::validate);
            sender.send(payloads);
        } catch (Exception e) {
            log.error("[AuditLog] failed to record audit log immediately - swallowed", e);
        }
    }
}
