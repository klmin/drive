package com.thinkfree.drive.auditlog.lookup.tenant.impl;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Ticker;
import com.thinkfree.drive.auditlog.lookup.tenant.TenantNameResolver;
import com.thinkfree.drive.tenant.data.TenantData;
import com.thinkfree.drive.tenant.repository.TenantQueryRepository;
import java.time.Duration;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * {@link TenantQueryRepository#findByTenantSeq(int)} 결과를 seq→이름으로 캐시하는 리졸버.
 * <p>
 * 업무 트랜잭션 안에서도 불린다 — 트랜잭션을 거는 서비스를 거치면 "없는 테넌트" 예외가 업무까지 롤백시키므로 저장소를 바로 읽는다.
 * 테넌트명은 거의 변하지 않아 {@link #TTL}(5분) 동안 캐시한다 — 이름을 바꾸면 그 뒤 최대 5분까지 감사 로그에 옛 이름이 남는다(표시용이라 허용).
 * 예전에는 프로세스 수명 동안 보관해 재기동 전까지 옛 이름이 남았고 크기 제한도 없었다.
 * 조회 실패·없는 테넌트는 캐시하지 않는다. 실패는 삼키고 null 반환 → scope.name만 생략되고 전송 자체는 진행된다.
 */
@Slf4j
@Service
public class CachedTenantNameResolver implements TenantNameResolver {

    static final Duration TTL = Duration.ofMinutes(5);
    static final long MAX_SIZE = 10_000;

    private final TenantQueryRepository tenantQueryRepository;
    private final Cache<Integer, String> cache;

    @Autowired
    public CachedTenantNameResolver(TenantQueryRepository tenantQueryRepository) {
        this(tenantQueryRepository, Ticker.systemTicker());
    }

    /** 테스트가 시간을 넘길 수 있게 Ticker 를 받는다 */
    CachedTenantNameResolver(TenantQueryRepository tenantQueryRepository, Ticker ticker) {
        this.tenantQueryRepository = tenantQueryRepository;
        this.cache = Caffeine.newBuilder()
                .expireAfterWrite(TTL)
                .maximumSize(MAX_SIZE)
                .ticker(ticker)
                .build();
    }

    @Override
    public String resolve(Integer tenantSeq) {
        if (tenantSeq == null) {
            return null;
        }
        String cached = cache.getIfPresent(tenantSeq);
        if (cached != null) {
            return cached;
        }
        try {
            TenantData tenant = tenantQueryRepository.findByTenantSeq(tenantSeq);
            String name = tenant != null ? tenant.getTenantName() : null;
            if (name != null) {
                cache.put(tenantSeq, name);
            }
            return name;
        } catch (Exception e) {
            log.warn("[AuditLog] tenant name resolve failed for tenantSeq={} - scope.name omitted", tenantSeq, e);
            return null;
        }
    }
}
