package com.stowbase.identity.adapter.in.web.superadmin.basedomain.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.stowbase.abstracts.AbstractMvcTest;
import com.stowbase.common.response.ApiResponse;
import com.stowbase.identity.adapter.in.web.superadmin.basedomain.request.SuperAdminBaseDomainUpsertRequest;
import com.stowbase.identity.adapter.in.web.superadmin.basedomain.response.SuperAdminBaseDomainResponse;
import com.stowbase.identity.security.WithMockUserCustom;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;

@WithMockUserCustom(roles = "ROLE_SUPER_ADMIN")
@Transactional
class SuperAdminBaseDomainControllerTest extends AbstractMvcTest {

    @BeforeAll
    static void setUp() {
        initBaseUrl("/api/v1/super-admin/base-domain");
    }

    @Test
    void find() {

        ApiResponse<SuperAdminBaseDomainResponse> response =
                getForObject(null, null, new TypeReference<>() {}, status().isOk());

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
