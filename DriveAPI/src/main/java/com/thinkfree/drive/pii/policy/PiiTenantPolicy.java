package com.thinkfree.drive.pii.policy;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.thinkfree.drive.docai.tenant.TextDemand;
import com.thinkfree.drive.systemconfig.service.SystemConfigFindService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * 테넌트 민감정보 탐지 설정(기본 꺼짐) — 컨슈머가 메시지마다 묻기 때문에 짧게 캐시한다(켜고 끈 뒤 최대 30초 늦게 반영).
 * 켜진 테넌트는 문서 AI 가 꺼져 있어도 본문을 추출한다({@link TextDemand}).
 */
@Component
@RequiredArgsConstructor
public class PiiTenantPolicy implements TextDemand {

    private static final int GLOBAL = 0;

    private final SystemConfigFindService systemConfigFindService;
    private final Cache<Integer, Boolean> cache = Caffeine.newBuilder().expireAfterWrite(Duration.ofSeconds(30)).maximumSize(10_000).build();

    public boolean isEnabled(Integer tenantSeq) {
        return cache.get(tenantSeq == null ? GLOBAL : tenantSeq, k -> systemConfigFindService.isPiiScanEnabled(tenantSeq));
    }

    @Override
    public boolean wantsText(Integer tenantSeq) {
        return isEnabled(tenantSeq);
    }

    public void evict(Integer tenantSeq) {
        cache.invalidate(tenantSeq == null ? GLOBAL : tenantSeq);
    }
}
