package com.stowbase.identity.adapter.in.web.auth.mfa.response;

import com.stowbase.common.annotation.StowbaseDateTimeFormat;
import com.stowbase.identity.adapter.in.web.auth.response.AuthLoginResponse;
import com.stowbase.identity.auth.result.AuthLoginResult;
import com.stowbase.identity.mfa.enums.MfaChallengeType;
import java.time.Instant;
import org.springframework.http.HttpStatus;

public record MfaSetupChallengeResponse(
        MfaChallengeType mfaChallengeType,
        String token,
        Integer expiresIn,
        @StowbaseDateTimeFormat Instant expiresAt) implements AuthLoginResponse {

    @Override
    public HttpStatus httpStatus() {
        return HttpStatus.PRECONDITION_REQUIRED;
    }

    public static MfaSetupChallengeResponse from(AuthLoginResult.MfaSetupChallenge result) {
        return new MfaSetupChallengeResponse(
                result.mfaChallengeType(), result.token(), result.expiresIn(), result.expiresAt());
    }
}
