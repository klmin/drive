package com.stowbase.audit.adapter.in.web.admin.auditlog.usecase;

import com.stowbase.common.exception.ApiException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.Semaphore;
import org.springframework.http.HttpStatus;

/** 동시에 허용할 내보내기 수(WAS 당) — 요청 스레드에서 쓰므로 느리게 받는 요청이 스레드를 다 차지하지 못하게 한다 */
final class AuditLogExportSlots {

    private final int max;
    private final int maxPerTenant;
    private final Semaphore slots;
    private final ConcurrentMap<Integer, Integer> runningByTenant = new ConcurrentHashMap<>();

    AuditLogExportSlots(int max, int maxPerTenant) {
        this.max = max;
        this.maxPerTenant = maxPerTenant;
        this.slots = new Semaphore(max);
    }

    /** 자리가 없으면 429. 받았으면 끝난 뒤 {@link #release} 로 돌려준다 */
    void acquire(int tenantSeq) {
        if (!slots.tryAcquire()) {
            throw tooMany();
        }
        if (runningByTenant.merge(tenantSeq, 1, Integer::sum) > maxPerTenant) {
            release(tenantSeq);
            throw tooMany();
        }
    }

    void release(int tenantSeq) {
        runningByTenant.computeIfPresent(tenantSeq, (seq, running) -> running == 1 ? null : running - 1);
        slots.release();
    }

    int running() {
        return max - slots.availablePermits();
    }

    private static ApiException tooMany() {
        return new ApiException(HttpStatus.TOO_MANY_REQUESTS, "다른 내보내기가 진행 중입니다. 잠시 뒤 다시 시도해 주세요.");
    }
}
