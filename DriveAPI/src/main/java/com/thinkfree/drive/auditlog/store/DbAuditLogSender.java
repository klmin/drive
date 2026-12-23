package com.thinkfree.drive.auditlog.store;

import com.thinkfree.drive.auditlog.payload.AuditLogPayload;
import com.thinkfree.drive.auditlog.sender.AuditLogSendException;
import com.thinkfree.drive.auditlog.sender.AuditLogSender;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/** 감사 로그를 tb_audit_log 에 저장한다 — Governance 로 보내지 않는 설치(기본) */
@Slf4j
@Component
@ConditionalOnProperty(name = "governance.audit.enabled", havingValue = "false", matchIfMissing = true)
public class DbAuditLogSender implements AuditLogSender, DisposableBean {

    private static final int QUEUE_CAPACITY = 1_000;

    private final AuditLogRepository repository;
    private final AuditLogRecordMapper recordMapper;
    private final TransactionTemplate tx;
    private final ThreadPoolTaskExecutor executor;

    public DbAuditLogSender(
            AuditLogRepository repository, AuditLogRecordMapper recordMapper, PlatformTransactionManager txManager) {
        this.repository = repository;
        this.recordMapper = recordMapper;
        this.tx = new TransactionTemplate(txManager);
        this.executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(2);
        executor.setQueueCapacity(QUEUE_CAPACITY);
        executor.setThreadNamePrefix("audit-store-");
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(10);
        executor.initialize();
    }

    /**
     * 업무와 따로 커밋한다 — 업무가 롤백돼도 남는다. 저장하지 못하면 되살릴 수 있게 내용을 로그에 남긴다.
     * 업무 트랜잭션이 아직 연결을 쥐고 있으면 다른 스레드에 맡긴다 — 요청마다 연결을 둘씩 잡으면 실패가 몰릴 때 풀이 서로 기다리다 멈춘다.
     */
    @Override
    public void send(List<AuditLogPayload> payloads) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            store(payloads);
            return;
        }
        try {
            executor.execute(() -> store(payloads));
        } catch (TaskRejectedException e) {
            throw notStored(payloads, e);
        }
    }

    private void store(List<AuditLogPayload> payloads) {
        try {
            tx.executeWithoutResult(s -> insert(payloads));
        } catch (RuntimeException e) {
            throw notStored(payloads, e);
        }
    }

    private static AuditLogSendException notStored(List<AuditLogPayload> payloads, RuntimeException cause) {
        log.error("[AuditLog] not stored: {}", payloads, cause);
        return new AuditLogSendException("audit log not stored", cause);
    }

    @Override
    public void destroy() {
        executor.shutdown();
    }

    @Override
    public boolean sendInTransaction(List<AuditLogPayload> payloads) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()
                || TransactionSynchronizationManager.isCurrentTransactionReadOnly()) {
            return false;
        }
        insert(payloads);
        return true;
    }

    private void insert(List<AuditLogPayload> payloads) {
        repository.insertAll(payloads.stream().map(recordMapper::toRecord).toList());
    }
}
