package com.stowbase.identity.mfa.result;

public record MfaChallengeResult(String challengeToken, int expiresIn, String challengeType) {}
