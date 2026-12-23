package com.stowbase.apikey.service;

import com.stowbase.config.security.WithMockUserCustom;
import lombok.extern.slf4j.Slf4j;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import com.stowbase.common.StowbaseIntegrationTest;
import org.springframework.transaction.annotation.Transactional;

@StowbaseIntegrationTest
@Slf4j
@WithMockUserCustom
@Transactional
class DefaultApiKeyServiceTest {
    
    @Autowired
    private ApiKeyService apiKeyService;

    @Test
    @Transactional
    void updateLastUsedDate() {
        String apiKey = "hNVqJPQpKcN_P8UDr9ZkjocC9H4kSSI_TRwkJxgYiMM";
        apiKeyService.updateLastUsedDate(apiKey, null);
    }
}