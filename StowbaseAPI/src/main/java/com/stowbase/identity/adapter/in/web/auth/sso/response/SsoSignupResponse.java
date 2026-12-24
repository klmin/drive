package com.stowbase.identity.adapter.in.web.auth.sso.response;

import com.stowbase.identity.user.enums.DefaultLandingPage;
import com.stowbase.identity.user.enums.RoleType;
import com.stowbase.identity.user.enums.UserLanguage;
import java.util.List;

public record SsoSignupResponse(
        Integer userSeq,
        String userId,
        String userName,
        Long totalQuotaByte,
        Long useQuotaByte,
        List<RoleType> roles,
        UserLanguage userLanguage,
        DefaultLandingPage defaultLandingPage,
        String accessToken,
        String refreshToken) {}
