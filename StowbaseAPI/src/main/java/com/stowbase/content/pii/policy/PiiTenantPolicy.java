package com.stowbase.content.pii.policy;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.stowbase.content.docai.tenant.TextDemand;
import com.stowbase.platform.systemconfig.service.SystemConfigFindService;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 테넌트 민감정보 설정 — 탐지(기본 꺼짐)와 외부 공유 정책(기본 WARN).
 * 컨슈머가 메시지마다, 공유가 요청마다 묻기 때문에 짧게 캐시한다(바꾼 뒤 최대 30초 늦게 반영, 바꾼 서버는 {@link #evict} 로 바로).
 * 탐지가 켜진 테넌트는 문서 AI 가 꺼져 있어도 본문을 추출한다({@link TextDemand}).
 */
@Component
@RequiredArgsConstructor
public class PiiTenantPolicy implements TextDemand {

    private static final int GLOBAL = 0;

    private final SystemConfigFindService systemConfigFindService;
    private final Cache<Integer, Settings> cache = Caffeine.newBuilder()
            .expireAfterWrite(Duration.ofSeconds(30))
            .maximumSize(10_000)
            .build();

    public boolean isEnabled(Integer tenantSeq) {
        return settings(tenantSeq).scanEnabled();
    }

    public PiiSharePolicy sharePolicy(Integer tenantSeq) {
        return settings(tenantSeq).sharePolicy();
    }

    @Override
    public boolean wantsText(Integer tenantSeq) {
        return isEnabled(tenantSeq);
    }

    public void evict(Integer tenantSeq) {
        cache.invalidate(tenantSeq == null ? GLOBAL : tenantSeq);
    }

    private Settings settings(Integer tenantSeq) {
        return cache.get(
                tenantSeq == null ? GLOBAL : tenantSeq,
                k -> new Settings(
                        systemConfigFindService.isPiiScanEnabled(tenantSeq),
                        PiiSharePolicy.parse(systemConfigFindService.findPiiSharePolicy(tenantSeq))));
    }

    private record Settings(boolean scanEnabled, PiiSharePolicy sharePolicy) {}
}
