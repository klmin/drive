package com.stowbase.identity.accessrestriction.service;

import com.stowbase.common.exception.ApiRuntimeException;
import com.stowbase.identity.access.exception.AccessErrorCode;
import com.stowbase.identity.accessrestriction.cache.AccessPolicyCache;
import com.stowbase.identity.accessrestriction.component.CountryCodeRegistry;
import com.stowbase.identity.accessrestriction.entity.AccessAllowedCountry;
import com.stowbase.identity.accessrestriction.repository.AccessAllowedCountryQueryRepository;
import com.stowbase.identity.accessrestriction.repository.AccessAllowedCountryRepository;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AccessAllowedCountryService {

    private final AccessAllowedCountryRepository accessAllowedCountryRepository;
    private final AccessAllowedCountryQueryRepository accessAllowedCountryQueryRepository;
    private final CountryCodeRegistry countryCodeRegistry;
    private final AccessPolicyCache accessPolicyCache;

    @Transactional
    public void replaceAllowedCountries(Integer tenantSeq, Integer loginUserSeq, List<String> countries) {
        countries.forEach(code -> {
            if (!countryCodeRegistry.isValid(code)) {
                throw ApiRuntimeException.type(AccessErrorCode.INVALID_COUNTRY_CODE)
                        .with("countryCode", code);
            }
        });
        accessPolicyCache.invalidate(tenantSeq);
        accessAllowedCountryRepository.deleteByTenant(tenantSeq);
        if (!countries.isEmpty()) {
            var entities = countries.stream()
                    .map(code -> AccessAllowedCountry.create(tenantSeq, code, loginUserSeq))
                    .toList();
            accessAllowedCountryRepository.insertAll(entities);
        }
    }

    @Transactional(readOnly = true)
    public List<String> findAllCountryCodes(Integer tenantSeq) {
        return accessAllowedCountryQueryRepository.findAllCountryCodes(tenantSeq);
    }

    /** 테넌트 삭제 — 이 테넌트의 행 전부 */
    public void deleteByTenant(Integer tenantSeq) {
        accessPolicyCache.invalidate(tenantSeq);
        accessAllowedCountryRepository.deleteByTenant(tenantSeq);
    }
}
