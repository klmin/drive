package com.stowbase.identity.adapter.in.web.auth.sso.response;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.stowbase.common.annotation.StowbaseDateTimeFormat;
import com.stowbase.identity.mfa.enums.MfaChallengeType;
import com.stowbase.identity.user.enums.DefaultLandingPage;
import com.stowbase.identity.user.enums.RoleType;
import com.stowbase.identity.user.enums.UserLanguage;
import java.time.Instant;
import java.util.List;
import org.springframework.http.HttpStatus;

public sealed interface SsoJwtLoginResponse
        permits SsoJwtLoginResponse.Login,
                SsoJwtLoginResponse.Mfa,
                SsoJwtLoginResponse.MfaSetup,
                SsoJwtLoginResponse.AlreadyLoggedIn {

    default HttpStatus httpStatus() {
        return HttpStatus.OK;
    }

    record Login(
            Integer userSeq,
            String userId,
            String userName,
            Long totalQuotaByte,
            Long useQuotaByte,
            List<RoleType> roles,
            UserLanguage userLanguage,
            DefaultLandingPage defaultLandingPage,
            @JsonIgnore String accessToken,
            @JsonIgnore String refreshToken)
            implements SsoJwtLoginResponse {}

    record Mfa(
            MfaChallengeType mfaChallengeType,
            String token,
            Integer expiresIn,
            @StowbaseDateTimeFormat Instant expiresAt,
            String challengeType)
            implements SsoJwtLoginResponse {
        @Override
        public HttpStatus httpStatus() {
            return HttpStatus.PRECONDITION_REQUIRED;
        }
    }

    record MfaSetup(
            MfaChallengeType mfaChallengeType,
            String token,
            Integer expiresIn,
            @StowbaseDateTimeFormat Instant expiresAt)
            implements SsoJwtLoginResponse {
        @Override
        public HttpStatus httpStatus() {
            return HttpStatus.PRECONDITION_REQUIRED;
        }
    }

    record AlreadyLoggedIn(String status) implements SsoJwtLoginResponse {
        public AlreadyLoggedIn() {
            this("already_logged_in");
        }
    }
}
