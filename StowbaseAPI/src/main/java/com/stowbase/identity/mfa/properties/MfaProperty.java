package com.stowbase.identity.mfa.properties;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("mfa")
public record MfaProperty(Totp totp) {
    public record Totp(
            String issuer, Duration period, Integer allowedSkewSteps, Integer digits, Setup setup, Login login) {
        public record Setup(Duration pendingTtl, Duration clearTtl) {}

        public record Login(
                Duration challengeTokenTtl, Duration setupChallengeTokenTtl, Duration confirmChallengeTokenTtl) {}
    }
}
