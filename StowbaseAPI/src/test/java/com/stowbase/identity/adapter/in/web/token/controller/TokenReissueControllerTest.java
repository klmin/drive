package com.stowbase.identity.adapter.in.web.token.controller;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.stowbase.abstracts.AbstractMvcTest;
import com.stowbase.common.constants.StowbaseConstants;
import com.stowbase.common.response.ApiResponse;
import com.stowbase.identity.adapter.in.web.token.response.TokenResponse;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;

@Transactional
class TokenReissueControllerTest extends AbstractMvcTest {

    private static final String baseUrl = "/api/v1/token/reissue";

    @Test
    @Disabled("dev DB 고정 데이터 의존(API_KEY_004) — StowbaseFixtures 로 옮길 때 다시 켠다")
    void reissueTokens() {

        String testToken = StowbaseConstants.BEARER
                + "eyJhbGciOiJIUzI1NiJ9.eyJ1c2VyU2VxIjoxLCJpYXQiOjE3NjUyNzEzMDIsImV4cCI6MTc2NTg3NjEwMn0.jYupO4AFHCbeR4Tt_rGz0t7S5I-h4wXBHcb68TDHPsg";

        ApiResponse<TokenResponse> response = response(
                MockMvcRequestBuilders.post(baseUrl).header(HttpHeaders.AUTHORIZATION, testToken),
                null,
                null,
                new TypeReference<>() {},
                status().isOk());

        Assertions.assertNotNull(response.getData());
        Assertions.assertEquals(HttpStatus.OK.value(), response.getCode());
        Assertions.assertEquals(HttpStatus.OK.getReasonPhrase(), response.getMessage());
        Assertions.assertNotNull(response.getData().getAccessToken());
        Assertions.assertNotNull(response.getData().getRefreshToken());
    }
}
