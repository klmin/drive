package com.stowbase.identity.sso.result;

import com.stowbase.identity.mfa.enums.MfaChallengeType;
import com.stowbase.identity.user.enums.DefaultLandingPage;
import com.stowbase.identity.user.enums.RoleType;
import com.stowbase.identity.user.enums.UserLanguage;
import java.time.Instant;
import java.util.List;

public sealed interface SsoJwtLoginResult
        permits SsoJwtLoginResult.Login,
                SsoJwtLoginResult.Mfa,
                SsoJwtLoginResult.MfaSetup,
                SsoJwtLoginResult.AlreadyLoggedIn {

    record Login(
            Integer userSeq,
            String userId,
            String userName,
            Long totalQuotaByte,
            Long useQuotaByte,
            List<RoleType> roles,
            UserLanguage userLanguage,
            DefaultLandingPage defaultLandingPage,
            String accessToken,
            String refreshToken)
            implements SsoJwtLoginResult {}

    record Mfa(
            MfaChallengeType mfaChallengeType, String token, Integer expiresIn, Instant expiresAt, String challengeType)
            implements SsoJwtLoginResult {}

    record MfaSetup(MfaChallengeType mfaChallengeType, String token, Integer expiresIn, Instant expiresAt)
            implements SsoJwtLoginResult {}

    record AlreadyLoggedIn() implements SsoJwtLoginResult {}
}
