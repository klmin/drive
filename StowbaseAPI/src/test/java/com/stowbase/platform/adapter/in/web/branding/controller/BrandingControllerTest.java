package com.stowbase.platform.adapter.in.web.branding.controller;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.stowbase.abstracts.AbstractMvcTest;
import com.stowbase.platform.adapter.in.web.branding.response.BrandingMetaResponse;
import lombok.extern.slf4j.Slf4j;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;

@Slf4j
@Transactional
class BrandingControllerTest extends AbstractMvcTest {

    @BeforeAll
    static void setUp() {
        initBaseUrl("/api/v1/branding");
    }

    @Test
    void getConfig_returnsMetaResponse() {
        BrandingMetaResponse response = getForObject(null, null, new TypeReference<>() {}, status().isOk());

        assertNotNull(response);
        assertNotNull(response.tabTitle());
        assertNotNull(response.serviceName());
    }
}
