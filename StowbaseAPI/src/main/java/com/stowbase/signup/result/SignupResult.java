package com.stowbase.signup.result;

import com.stowbase.user.enums.DefaultLandingPage;
import com.stowbase.user.enums.RoleType;
import com.stowbase.user.enums.UserLanguage;
import java.util.List;

public record SignupResult(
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
