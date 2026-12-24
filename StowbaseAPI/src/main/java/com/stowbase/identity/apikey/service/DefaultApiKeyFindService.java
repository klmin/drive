package com.stowbase.identity.apikey.service;

import com.stowbase.common.valid.StowbaseAssert;
import com.stowbase.identity.apikey.data.ApiKeyData;
import com.stowbase.identity.apikey.data.ApiKeyRef;
import com.stowbase.identity.apikey.exception.ApiKeyErrorCode;
import com.stowbase.identity.apikey.query.ApiKeyListQuery;
import com.stowbase.identity.apikey.repository.ApiKeyQueryRepository;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DefaultApiKeyFindService implements ApiKeyFindService {

    private final ApiKeyQueryRepository apiKeyQueryRepository;

    @Override
    public List<ApiKeyData> findAll(ApiKeyListQuery query) {
        return apiKeyQueryRepository.findAll(query);
    }

    @Override
    public List<ApiKeyData> findAllByRegisterUser(ApiKeyListQuery query) {
        return apiKeyQueryRepository.findAllByRegisterUser(query);
    }

    @Override
    public List<ApiKeyData> findAllForSuperAdmin(ApiKeyListQuery query) {
        return apiKeyQueryRepository.findAllForSuperAdmin(query);
    }

    @Override
    public ApiKeyData findActiveByApiKey(String apiKey, Integer tenantSeq) {
        return apiKeyQueryRepository.findActiveByApiKey(apiKey, tenantSeq);
    }

    @Override
    public boolean isUsable(ApiKeyRef ref) {
        ApiKeyData active = apiKeyQueryRepository.findActiveById(ref.seq());
        return active != null && ApiKeyRef.of(active).equals(ref);
    }

    @Override
    public Integer findTenantSeqByApiKeySeq(int apiKeySeq) {
        ApiKeyData data = apiKeyQueryRepository.findById(apiKeySeq); // PK 단건 DTO + Java 판정(W5)
        Integer tenantSeq = data == null ? null : data.getTenantSeq();
        StowbaseAssert.throwIfNull(tenantSeq, ApiKeyErrorCode.API_KEY_NOT_FOUND);
        return tenantSeq;
    }
}
