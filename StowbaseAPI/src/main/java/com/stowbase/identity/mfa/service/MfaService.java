package com.stowbase.identity.mfa.service;

import com.stowbase.common.constants.StowbaseConstants;
import com.stowbase.common.valid.StowbaseAssert;
import com.stowbase.identity.auth.utils.JwtProvider;
import com.stowbase.identity.mfa.exception.MfaErrorCode;
import com.stowbase.identity.mfa.handler.MfaHandler;
import com.stowbase.identity.mfa.properties.MfaProperty;
import com.stowbase.identity.mfa.registry.MfaHandlerRegistry;
import com.stowbase.identity.mfa.result.MfaChallengeResult;
import com.stowbase.identity.mfa.result.MfaLoginSetupResult;
import com.stowbase.identity.mfa.result.MfaSetupChallengeResult;
import com.stowbase.identity.mfa.result.MfaSetupResult;
import com.stowbase.identity.user.data.UserAuthData;
import com.stowbase.identity.user.enums.MfaMethod;
import com.stowbase.identity.user.service.UserService;
import java.time.Duration;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class MfaService {

    private final MfaProperty mfaProperty;
    private final MfaHandlerRegistry mfaHandlerRegistry;
    private final UserService userService;
    private final JwtProvider jwtProvider;

    public void confirmSetup(int userSeq, String code, MfaMethod method) {
        mfaHandlerRegistry.get(method).confirm(userSeq, code);
    }

    public void verify(UserAuthData user, String code) {

        StowbaseAssert.throwIfAnyNull(MfaErrorCode.MFA_NOT_ENABLED, user.getMfaMethod(), user.getMfaSecretKey());
        StowbaseAssert.throwIfFalse(user.getMfaStatus().isEnabled(), MfaErrorCode.MFA_NOT_ENABLED);

        MfaHandler handler = mfaHandlerRegistry.get(user.getMfaMethod());
        var verify = handler.verify(user.getMfaSecretKey(), code);
        StowbaseAssert.throwIfFalse(verify, MfaErrorCode.MFA_INVALID_CODE);
    }

    public void cancel(int userSeq, int tenantSeq) {
        userService.cancelMfa(userSeq, tenantSeq);
    }

    public int cleanupPendingSetup(Instant now) {
        Instant cutoffAt = now.minus(mfaProperty.totp().setup().clearTtl());
        return userService.clearPendingMfaTotp(cutoffAt, StowbaseConstants.SUPER_ADMIN_USER_SEQ);
    }

    public MfaChallengeResult issueMfaChallenge(int userSeq, MfaMethod mfaMethod) {
        Duration ttl = mfaProperty.totp().login().challengeTokenTtl();
        String token = jwtProvider.createMfaChallengeToken(userSeq, ttl);
        return new MfaChallengeResult(
                token, (int) ttl.toSeconds(), mfaMethod.name().toLowerCase());
    }

    public MfaSetupChallengeResult issueMfaSetupChallenge(int userSeq) {
        Duration ttl = mfaProperty.totp().login().setupChallengeTokenTtl();
        String setupToken = jwtProvider.createMfaSetupChallengeToken(userSeq, ttl);
        return new MfaSetupChallengeResult(setupToken, (int) ttl.toSeconds());
    }

    public MfaLoginSetupResult setupMfaForLogin(int userSeq, String userId, MfaMethod method) {
        Duration ttl = mfaProperty.totp().login().confirmChallengeTokenTtl();
        MfaSetupResult result = mfaHandlerRegistry.get(method).setup(userSeq, userId);
        String confirmToken = jwtProvider.createMfaConfirmChallengeToken(userSeq, ttl);
        return new MfaLoginSetupResult(result.otpAuthUri(), confirmToken, (int) ttl.toSeconds());
    }
}
