package com.stowbase.identity.adapter.in.web.admin.accessrestriction.controller;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.stowbase.abstracts.AbstractMvcTest;
import com.stowbase.common.response.ApiResponse;
import com.stowbase.identity.adapter.in.web.admin.accessrestriction.request.AllowedIpsUpdateRequest;
import com.stowbase.identity.security.WithMockUserCustom;
import java.util.List;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;

@WithMockUserCustom // (tenantSeq = 3)
@Transactional // 허용 IP·국가를 커밋하면 같은 컨텍스트의 이후 MVC 테스트(127.0.0.1)가 접근 제한에 막힌다
class AccessAllowedIpControllerTest extends AbstractMvcTest {

    @BeforeAll
    static void setUp() {
        initBaseUrl("/api/v1/admins/access-restriction");
        // changeTestHost();
    }

    @Test
    void putAllowedIps() {
        var request = new AllowedIpsUpdateRequest(List.of("203.0.113.0/24", "10.0.0.1/32", "192.168.1.0/24"));
        ApiResponse<Void> response = putForObject("ips", request, new TypeReference<>() {}, status().isOk());
        Assertions.assertEquals(OK.value(), response.getCode());
    }

    @Test
    void putAllowedIps_빈목록이면_전체삭제() {
        var request = new AllowedIpsUpdateRequest(List.of());
        ApiResponse<Void> response = putForObject("ips", request, new TypeReference<>() {}, status().isOk());
        Assertions.assertEquals(OK.value(), response.getCode());
    }

    @Test
    void putAllowedIps_null이면_400() {
        var request = new AllowedIpsUpdateRequest(null);
        putForObject("ips", request, new TypeReference<>() {}, status().isBadRequest());
    }

    @Test
    void putAllowedIps_유효하지않은CIDR이면_400() {
        var request = new AllowedIpsUpdateRequest(List.of("invalid-ip"));
        putForObject("ips", request, new TypeReference<>() {}, status().isBadRequest());
    }
}
