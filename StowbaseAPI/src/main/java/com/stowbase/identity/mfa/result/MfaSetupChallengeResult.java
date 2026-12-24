package com.stowbase.identity.mfa.result;

public record MfaSetupChallengeResult(String setupToken, int expiresIn) {}
