package com.thinkfree.drive.auditlog.store;

import com.thinkfree.drive.auditlog.config.AuditLogProperty;
import com.thinkfree.drive.scheduler.annotation.ConditionalOnBatchScheduler;
import com.thinkfree.drive.scheduler.constants.SchedulerConstant;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 보관 기간이 지난 감사 로그를 지운다 — Governance 전송으로 바꾼 설치에 남은 행도 */
@Slf4j
@Component
@ConditionalOnBatchScheduler
@RequiredArgsConstructor
public class AuditLogCleanupScheduler {

    private static final int BATCH_SIZE = 5_000;

    private final AuditLogRepository repository;
    private final AuditLogProperty property;

    @Scheduled(cron = SchedulerConstant.CRON_AUDIT_LOG_RETENTION)
    @SchedulerLock(name = SchedulerConstant.LOCK_AUDIT_LOG_RETENTION)
    public void deleteExpired() {
        Instant threshold = Instant.now().minus(property.retention());
        int total = 0;
        int deleted;
        do {
            deleted = repository.deleteOccurredBefore(threshold, BATCH_SIZE);
            total += deleted;
        } while (deleted == BATCH_SIZE);
        if (total > 0) {
            log.info("[AuditLog] deleted expired logs: {}", total);
        }
    }
}
