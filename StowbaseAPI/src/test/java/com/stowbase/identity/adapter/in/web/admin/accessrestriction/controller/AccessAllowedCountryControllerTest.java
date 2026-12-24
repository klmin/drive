package com.stowbase.identity.adapter.in.web.admin.accessrestriction.controller;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.stowbase.abstracts.AbstractMvcTest;
import com.stowbase.common.response.ApiResponse;
import com.stowbase.identity.adapter.in.web.admin.accessrestriction.request.AllowedCountriesUpdateRequest;
import com.stowbase.identity.security.WithMockUserCustom;
import java.util.List;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;

@WithMockUserCustom // (tenantSeq = 3)
@Transactional // 허용 IP·국가를 커밋하면 같은 컨텍스트의 이후 MVC 테스트(127.0.0.1)가 접근 제한에 막힌다
class AccessAllowedCountryControllerTest extends AbstractMvcTest {

    @BeforeAll
    static void setUp() {
        initBaseUrl("/api/v1/admins/access-restriction");
        // changeTestHost();
    }

    @Test
    void putAllowedCountries() {
        var request = new AllowedCountriesUpdateRequest(List.of("KR", "GA"));
        ApiResponse<Void> response = putForObject("countries", request, new TypeReference<>() {}, status().isOk());
        Assertions.assertEquals(OK.value(), response.getCode());
    }

    @Test
    void putAllowedCountries_빈목록이면_전체삭제() {
        var request = new AllowedCountriesUpdateRequest(List.of());
        ApiResponse<Void> response = putForObject("countries", request, new TypeReference<>() {}, status().isOk());
        Assertions.assertEquals(OK.value(), response.getCode());
    }

    @Test
    void putAllowedCountries_null이면_400() {
        var request = new AllowedCountriesUpdateRequest(null);
        putForObject("countries", request, new TypeReference<>() {}, status().isBadRequest());
    }
}
