package com.stowbase.api.v1.auth.mfa.response;

import com.stowbase.auth.result.LoginMfaSetupResult;
import com.stowbase.global.annotation.StowbaseDateTimeFormat;

import java.time.Instant;

public record MfaSetupResponse(
        String otpAuthUri,
        String confirmToken,
        Integer expiresIn,
        @StowbaseDateTimeFormat
        Instant expiresAt
) {
    public static MfaSetupResponse from(LoginMfaSetupResult result) {
        return new MfaSetupResponse(
                result.otpAuthUri(),
                result.confirmToken(),
                result.expiresIn(),
                result.expiresAt()
        );
    }
}
