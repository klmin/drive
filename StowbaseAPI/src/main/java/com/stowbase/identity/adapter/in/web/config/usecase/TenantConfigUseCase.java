package com.stowbase.identity.adapter.in.web.config.usecase;

import com.stowbase.common.security.TenantContext;
import com.stowbase.identity.adapter.in.web.config.response.TenantConfigResponse;
import com.stowbase.identity.tenant.service.TenantFindService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class TenantConfigUseCase {

    private final TenantFindService tenantFindService;

    /** 요청 테넌트의 유형·사용자 모드 — 화면의 버튼 on/off 용(거부 판정은 TenantPolicy) */
    public TenantConfigResponse getTenantConfig() {
        var tenant = tenantFindService.findByTenantSeq(TenantContext.getOrThrow());
        return new TenantConfigResponse(tenant.getTenantType(), tenant.getUserMode());
    }
}
