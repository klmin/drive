package com.stowbase.content.docai.tenant;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.stowbase.platform.systemconfig.service.SystemConfigFindService;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * 테넌트 opt-in(기본 꺼짐) — 컨슈머가 메시지마다 묻기 때문에 짧게 캐시한다(관리자가 켜고 끈 뒤 최대 30초 늦게 반영).
 * 꺼진 테넌트는 색인(임베딩)·요약·질의를 하지 않는다. 삭제·이동 반영(메타)은 테넌트 설정과 상관없이 처리한다.
 * 추출은 다른 기능({@link TextDemand})이 원하면 문서 AI 가 꺼져 있어도 한다.
 */
@Component
@RequiredArgsConstructor
public class DocumentAiTenantPolicy {

    /** 단일 테넌트 설치(tenant_seq NULL)의 캐시 키 — tb_system_config 유니크 키의 COALESCE(tenant_seq, 0) 과 같은 규칙 */
    private static final int GLOBAL = 0;

    private final SystemConfigFindService systemConfigFindService;
    private final ObjectProvider<TextDemand> textDemands;
    private final Cache<Integer, Boolean> cache = Caffeine.newBuilder()
            .expireAfterWrite(Duration.ofSeconds(30))
            .maximumSize(10_000)
            .build();

    public boolean isEnabled(Integer tenantSeq) {
        return cache.get(
                tenantSeq == null ? GLOBAL : tenantSeq, k -> systemConfigFindService.isDocumentAiEnabled(tenantSeq));
    }

    /** 본문을 추출할 테넌트인가 — 문서 AI 가 켜졌거나, 본문이 필요한 다른 기능이 켜졌거나 */
    public boolean needsText(Integer tenantSeq) {
        return isEnabled(tenantSeq) || textDemands.stream().anyMatch(d -> d.wantsText(tenantSeq));
    }

    public void evict(Integer tenantSeq) {
        cache.invalidate(tenantSeq == null ? GLOBAL : tenantSeq);
    }
}
