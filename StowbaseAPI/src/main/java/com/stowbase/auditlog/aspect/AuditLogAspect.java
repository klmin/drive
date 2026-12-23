package com.thinkfree.drive.auditlog.aspect;

import com.thinkfree.drive.auditlog.aspect.annotation.AuditLog;
import com.thinkfree.drive.auditlog.context.AuditLogContextHolder;
import com.thinkfree.drive.auditlog.enums.EventName;
import com.thinkfree.drive.auditlog.payload.AuditLogPayload;
import com.thinkfree.drive.auditlog.payload.AuditLogPayloads;
import com.thinkfree.drive.auditlog.sender.AuditLogSender;
import com.thinkfree.drive.auditlog.validator.AuditLogPayloadValidator;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * {@code @AuditLog}가 붙은 메서드가 끝나면 공통 필드를 채우고
 * {@link AuditLogContextHolder}에 쌓인 이벤트(+ 어노테이션이 지정한 bare 이벤트)를 합쳐 전송한다.
 * <p>
 * 전송 시점:
 * <ul>
 *   <li>정상 종료, 트랜잭션 안 → 저장소가 같은 DB 면 그 트랜잭션에 함께 기록한다({@link AuditLogSender#sendInTransaction}).
 *       아니면 <b>커밋된 뒤</b>에 보낸다. 어느 쪽이든 롤백된 작업의 성공 로그는 남지 않는다.
 *       payload 는 요청 컨텍스트가 살아 있는 지금 만든다(커밋 콜백 시점엔 정리됐을 수 있다).
 *       {@code @Transactional} 과 같은 메서드에 붙으면 이 Aspect 가 트랜잭션 안쪽에서 돈다(AuditLogStoreIntegrationTest).</li>
 *   <li>정상 종료, 트랜잭션 없음 → 즉시 보낸다.</li>
 *   <li>예외 종료 → 실패 자체가 감사 대상이므로 롤백 여부와 무관하게 즉시 따로 보낸다.</li>
 * </ul>
 * 함께 기록하는 경우만 빼고, 감사 로그 처리 실패는 원본 비즈니스 로직에 영향을 주지 않게 삼킨다.
 */
@Aspect
@Component
@RequiredArgsConstructor
@Slf4j
public class AuditLogAspect {

    private final AuditLogPayloadValidator auditLogPayloadValidator;
    private final AuditLogSender auditLogSender;

    @Around("@annotation(auditLog)")
    public Object around(ProceedingJoinPoint pjp, AuditLog auditLog) throws Throwable {
        try {
            Object result = proceed(pjp, auditLog);
            recordSuccess(auditLog.eventName());
            return result;
        } finally {
            AuditLogContextHolder.clear();
        }
    }

    private Object proceed(ProceedingJoinPoint pjp, AuditLog auditLog) throws Throwable {
        try {
            return pjp.proceed();
        } catch (Throwable t) {
            send(buildPayloads(auditLog.exceptionEventName(), false));
            throw t;
        }
    }

    private void recordSuccess(EventName[] bareEventNames) {
        List<AuditLogPayload> payloads = buildPayloads(bareEventNames, true);
        if (payloads.isEmpty()) {
            return;
        }
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            send(payloads);
        } else if (!auditLogSender.sendInTransaction(payloads)) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    send(payloads);
                }
            });
        }
    }

    /** 만들지 못하면 비운다 — 감사 로그 처리(빌드/검증) 실패는 원본 비즈니스 흐름에 영향을 주지 않는다. */
    private List<AuditLogPayload> buildPayloads(EventName[] bareEventNames, boolean success) {
        try {
            List<AuditLogPayload> payloads = Stream.concat(
                            AuditLogContextHolder.getAll().stream()
                                    .map(context -> AuditLogPayloads.of(context.getEventName(), context, success)),
                            Arrays.stream(bareEventNames)
                                    .map(eventName -> AuditLogPayloads.of(eventName, null, success)))
                    .toList();
            payloads.forEach(auditLogPayloadValidator::validate);
            return payloads;
        } catch (Exception e) {
            log.error("[AuditLog] failed to record audit log - swallowed", e);
            return List.of();
        }
    }

    private void send(List<AuditLogPayload> payloads) {
        if (payloads.isEmpty()) {
            return;
        }
        try {
            auditLogSender.send(payloads);
            log.debug("[AuditLog] sent {} event(s)", payloads.size());
        } catch (Exception e) {
            log.error("[AuditLog] failed to send audit log - swallowed", e);
        }
    }
}
