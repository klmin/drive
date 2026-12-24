package com.stowbase.identity.adapter.in.web.superadmin.basedomain.usecase;

import com.stowbase.identity.adapter.in.web.superadmin.basedomain.request.SuperAdminBaseDomainUpsertRequest;
import com.stowbase.identity.adapter.in.web.superadmin.basedomain.response.SuperAdminBaseDomainResponse;
import com.stowbase.identity.tenant.addressing.TenantAddressingStrategy;
import com.stowbase.identity.tenant.cache.HostTenantCache;
import com.stowbase.identity.tenant.service.TenantService;
import com.stowbase.platform.basedomain.data.BaseDomainData;
import com.stowbase.platform.basedomain.result.BaseDomainUpsertResult;
import com.stowbase.platform.basedomain.service.BaseDomainFindService;
import com.stowbase.platform.basedomain.service.BaseDomainService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class SuperAdminBaseDomainUseCase {

    private final BaseDomainFindService baseDomainFindService;
    private final BaseDomainService baseDomainService;
    private final TenantService tenantService;
    private final HostTenantCache hostTenantCache;
    private final TenantAddressingStrategy tenantAddressing;

    public SuperAdminBaseDomainResponse get() {
        BaseDomainData current = baseDomainFindService.findCurrent();
        if (current == null) {
            return new SuperAdminBaseDomainResponse(null, null, null, null, null, null);
        }
        return new SuperAdminBaseDomainResponse(
                current.getBaseDomainSeq(),
                current.getBaseDomain(),
                current.getScheme(),
                current.getPort(),
                current.getAddress(),
                tenantAddressing.displayAddress(current, SuperAdminBaseDomainResponse.SLUG));
    }

    @Transactional
    public void upsert(SuperAdminBaseDomainUpsertRequest request) {

        BaseDomainData current = baseDomainFindService.findCurrent();
        BaseDomainUpsertResult saved = baseDomainService.upsert(request.bd());

        // 첫 등록이면 도메인이 있는 SELF_MANAGED 테넌트 전부, 변경이면 이 베이스 도메인에 묶인 테넌트를 재바인딩(대상 로드·도메인 계산은 Service)
        tenantService.rebindToBaseDomain(saved.baseDomainSeq(), saved.baseDomain(), current == null);

        hostTenantCache.invalidateAll();
    }
}
