package com.stowbase.mfa.result;

public record MfaSetupChallengeResult(
        String setupToken,
        int expiresIn
) {
}
