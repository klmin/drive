package com.stowbase.api.v1.superadmin.basedomain.controller;

import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import com.stowbase.abstracts.AbstractMvcTest;
import com.stowbase.api.response.ApiResponse;
import com.stowbase.api.v1.superadmin.basedomain.request.SuperAdminBaseDomainUpsertRequest;
import com.stowbase.api.v1.superadmin.basedomain.response.SuperAdminBaseDomainResponse;
import com.stowbase.config.security.WithMockUserCustom;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WithMockUserCustom(roles = "ROLE_SUPER_ADMIN")
@Transactional
class SuperAdminBaseDomainControllerTest extends AbstractMvcTest {

    @BeforeAll
    static void setUp() {
        initBaseUrl("/api/v1/super-admin/base-domain");
    }

    @Test
    void find() {

        ApiResponse<SuperAdminBaseDomainResponse> response = getForObject(null, null, new TypeReference<>() {}, status().isOk());

        assertEquals(OK.value(), response.getCode());
        assertEquals(OK.getReasonPhrase(), response.getMessage());
    }

    @Test
    void upsert() {

        var request = new SuperAdminBaseDomainUpsertRequest("stowbase.example.com");

        ApiResponse<Void> response = putForObject(null, request, new TypeReference<>() {}, status().isOk());

        assertEquals(OK.value(), response.getCode());
        assertEquals(OK.getReasonPhrase(), response.getMessage());
    }
}
