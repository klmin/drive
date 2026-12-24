package com.stowbase.identity.adapter.in.web.admin.accessrestriction.usecase;

import com.stowbase.common.security.TenantContext;
import com.stowbase.identity.accessrestriction.service.AccessAllowedCountryService;
import com.stowbase.identity.adapter.in.web.admin.accessrestriction.request.AllowedCountriesUpdateRequest;
import com.stowbase.identity.tenant.policy.TenantFeature;
import com.stowbase.identity.tenant.policy.TenantFeatureRequired;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class AccessAllowedCountryUseCase {

    private final AccessAllowedCountryService accessAllowedCountryService;

    @TenantFeatureRequired(TenantFeature.ACCESS_RESTRICTION)
    public void putAllowedCountries(AllowedCountriesUpdateRequest request, int requestUserSeq) {
        accessAllowedCountryService.replaceAllowedCountries(
                TenantContext.getOrThrow(), requestUserSeq, request.countries());
    }
}
