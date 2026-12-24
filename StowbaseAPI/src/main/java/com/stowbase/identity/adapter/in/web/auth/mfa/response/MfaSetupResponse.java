package com.stowbase.identity.adapter.in.web.auth.mfa.response;

import com.stowbase.common.annotation.StowbaseDateTimeFormat;
import com.stowbase.identity.auth.result.LoginMfaSetupResult;
import java.time.Instant;

public record MfaSetupResponse(
        String otpAuthUri,
        String confirmToken,
        Integer expiresIn,
        @StowbaseDateTimeFormat Instant expiresAt) {
    public static MfaSetupResponse from(LoginMfaSetupResult result) {
        return new MfaSetupResponse(result.otpAuthUri(), result.confirmToken(), result.expiresIn(), result.expiresAt());
    }
}
