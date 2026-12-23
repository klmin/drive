package com.stowbase.mfa.result;

public record MfaChallengeResult(
        String challengeToken,
        int expiresIn,
        String challengeType
) {
}
