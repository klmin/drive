package com.stowbase.api.v1.auth.mfa.response;

import com.stowbase.api.v1.auth.response.AuthLoginResponse;
import com.stowbase.auth.result.AuthLoginResult;
import com.stowbase.global.annotation.StowbaseDateTimeFormat;
import com.stowbase.mfa.enums.MfaChallengeType;
import org.springframework.http.HttpStatus;

import java.time.Instant;

public record MfaSetupChallengeResponse
(
    MfaChallengeType mfaChallengeType,
    String token,
    Integer expiresIn,
    @StowbaseDateTimeFormat Instant expiresAt
)
    implements AuthLoginResponse
{

    @Override
    public HttpStatus httpStatus() {
        return HttpStatus.PRECONDITION_REQUIRED;
    }

    public static MfaSetupChallengeResponse from(AuthLoginResult.MfaSetupChallenge result) {
        return new MfaSetupChallengeResponse(
                result.mfaChallengeType(),
                result.token(),
                result.expiresIn(),
                result.expiresAt()
        );
    }
}
