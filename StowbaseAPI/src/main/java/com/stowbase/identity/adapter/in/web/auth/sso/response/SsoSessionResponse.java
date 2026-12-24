package com.stowbase.identity.adapter.in.web.auth.sso.response;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.stowbase.common.annotation.StowbaseDateTimeFormat;
import com.stowbase.identity.sso.enums.SsoSessionStatus;
import com.stowbase.identity.user.enums.DefaultLandingPage;
import com.stowbase.identity.user.enums.RoleType;
import com.stowbase.identity.user.enums.UserLanguage;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;

public sealed interface SsoSessionResponse
        permits SsoSessionResponse.Login,
                SsoSessionResponse.Mfa,
                SsoSessionResponse.MfaSetup,
                SsoSessionResponse.Signup,
                SsoSessionResponse.Error {

    @JsonProperty("status")
    SsoSessionStatus status();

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
            implements SsoSessionResponse {
        @Override
        public SsoSessionStatus status() {
            return SsoSessionStatus.LOGIN;
        }
    }

    @Schema(name = "SsoSessionMfa") // 같은 이름의 record 와 스키마가 합쳐지지 않게
    record Mfa(
            String token,
            Integer expiresIn,
            @StowbaseDateTimeFormat Instant expiresAt,
            String challengeType) implements SsoSessionResponse {
        @Override
        public SsoSessionStatus status() {
            return SsoSessionStatus.MFA_VERIFY;
        }
    }

    @Schema(name = "SsoSessionMfaSetup") // 같은 이름의 record 와 스키마가 합쳐지지 않게
    record MfaSetup(
            String token,
            Integer expiresIn,
            @StowbaseDateTimeFormat Instant expiresAt) implements SsoSessionResponse {
        @Override
        public SsoSessionStatus status() {
            return SsoSessionStatus.MFA_SETUP;
        }
    }

    record Signup(String email, String name, String signupToken) implements SsoSessionResponse {
        @Override
        public SsoSessionStatus status() {
            return SsoSessionStatus.SIGN_UP;
        }
    }

    record Error(String errorCode, Integer errorStatus) implements SsoSessionResponse {
        @Override
        public SsoSessionStatus status() {
            return SsoSessionStatus.ERROR;
        }
    }
}
