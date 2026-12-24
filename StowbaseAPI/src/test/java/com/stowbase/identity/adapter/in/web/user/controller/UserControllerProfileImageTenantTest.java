package com.stowbase.identity.adapter.in.web.user.controller;

import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.stowbase.common.security.TenantContext;
import com.stowbase.identity.adapter.in.web.user.usecase.UserUseCase;
import com.stowbase.identity.auth.ratelimit.LoginRateLimitGuard;
import com.stowbase.identity.user.dto.ProfileImageResult;
import com.stowbase.identity.user.service.UserService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** 로그인 없이 여는 프로필 이미지 — 요청 주소의 테넌트를 넘겨 다른 테넌트의 사용자를 걸러 낸다. */
@DisplayName("GET /api/v1/users/{userSeq}/profile-image 테넌트 전달")
class UserControllerProfileImageTenantTest {

    private static final int TENANT_SEQ = 3;
    private static final int USER_SEQ = 7;

    private final UserService userService = mock(UserService.class);
    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(
                    new UserController(mock(UserUseCase.class), userService, mock(LoginRateLimitGuard.class)))
            .build();

    @AfterEach
    void clearContext() {
        TenantContext.clear();
    }

    @Test
    @DisplayName("요청 주소의 테넌트를 서비스로 넘긴다")
    void passesRequestTenant() throws Exception {
        TenantContext.set(TENANT_SEQ);
        given(userService.downloadProfileImage(TENANT_SEQ, USER_SEQ)).willReturn(ProfileImageResult.empty());

        mockMvc.perform(get("/api/v1/users/{userSeq}/profile-image", USER_SEQ));

        verify(userService).downloadProfileImage(TENANT_SEQ, USER_SEQ);
    }

    @Test
    @DisplayName("주소로 테넌트가 정해지지 않으면 null 을 넘긴다")
    void passesNullWithoutTenant() throws Exception {
        given(userService.downloadProfileImage(null, USER_SEQ)).willReturn(ProfileImageResult.empty());

        mockMvc.perform(get("/api/v1/users/{userSeq}/profile-image", USER_SEQ));

        verify(userService).downloadProfileImage(null, USER_SEQ);
    }
}
