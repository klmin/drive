package com.stowbase.api.v1.auth.mfa.response;

import com.stowbase.api.v1.auth.response.AuthLoginResponse;
import com.stowbase.auth.result.AuthLoginResult;
import com.stowbase.global.annotation.StowbaseDateTimeFormat;
import com.stowbase.mfa.enums.MfaChallengeType;
import java.time.Instant;
import org.springframework.http.HttpStatus;

public record MfaChallengeResponse(
        MfaChallengeType mfaChallengeType,
        String token,
        Integer expiresIn,
        @StowbaseDateTimeFormat Instant expiresAt,
        String challengeType)
        implements AuthLoginResponse {

    @Override
    public HttpStatus httpStatus() {
        return HttpStatus.PRECONDITION_REQUIRED;
    }

    public static MfaChallengeResponse from(AuthLoginResult.MfaChallenge result) {
        return new MfaChallengeResponse(
                result.mfaChallengeType(),
                result.token(),
                result.expiresIn(),
                result.expiresAt(),
                result.challengeType());
    }
}
