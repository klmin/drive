package com.stowbase.api.v1.admin.accessrestriction.usecase;

import com.stowbase.accessrestriction.service.AccessAllowedCountryService;
import com.stowbase.api.v1.admin.accessrestriction.request.AllowedCountriesUpdateRequest;
import com.stowbase.common.security.TenantContext;
import com.stowbase.tenant.policy.TenantFeature;
import com.stowbase.tenant.policy.TenantFeatureRequired;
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
