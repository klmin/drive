package com.stowbase.mfa.result;

public record MfaLoginSetupResult(
        String otpAuthUri,
        String confirmToken,
        int expiresIn
) {
}
