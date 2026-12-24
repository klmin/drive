package com.stowbase.identity.mfa.handler;

import com.stowbase.common.exception.ApiRuntimeException;
import com.stowbase.common.valid.StowbaseAssert;
import com.stowbase.identity.mfa.exception.MfaErrorCode;
import com.stowbase.identity.mfa.properties.MfaProperty;
import com.stowbase.identity.mfa.result.MfaSetupResult;
import com.stowbase.identity.mfa.totp.OtpAuthUri;
import com.stowbase.identity.user.data.UserAuthData;
import com.stowbase.identity.user.enums.MfaMethod;
import com.stowbase.identity.user.service.UserFindService;
import com.stowbase.identity.user.service.UserService;
import dev.samstevens.totp.code.CodeVerifier;
import dev.samstevens.totp.code.HashingAlgorithm;
import dev.samstevens.totp.secret.SecretGenerator;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class TotpMfaHandler implements MfaHandler {

    private final MfaProperty mfaProperty;
    private final CodeVerifier codeVerifier;
    private final SecretGenerator secretGenerator;
    private final UserFindService userFindService;
    private final UserService userService;

    @Override
    public MfaMethod supports() {
        return MfaMethod.TOTP;
    }

    @Override
    public MfaSetupResult setup(Integer userSeq, String userId) {

        UserAuthData user = userFindService.findAuthByUserSeq(userSeq);

        if (user.getMfaStatus().isEnabled()) {
            throw ApiRuntimeException.type(MfaErrorCode.MFA_ALREADY_ENABLED);
        }

        String secretKey = secretGenerator.generate();

        userService.setupMfaTotp(userSeq, secretKey);

        var totp = mfaProperty.totp();
        var otpAuthUri = OtpAuthUri.totp(
                totp.issuer(),
                userId,
                secretKey,
                HashingAlgorithm.SHA1,
                totp.digits(),
                totp.period().toSeconds());

        return new MfaSetupResult(otpAuthUri.toUriString());
    }

    @Override
    public void confirm(Integer userSeq, String code) {

        UserAuthData user = userFindService.findAuthByUserSeq(userSeq);

        if (!user.getMfaStatus().isPending()) {
            throw ApiRuntimeException.type(MfaErrorCode.MFA_NOT_PENDING);
        }

        var verify = verify(user.getMfaSecretKey(), code);
        StowbaseAssert.throwIfFalse(verify, MfaErrorCode.MFA_INVALID_CODE);

        var mfaConfirmDate = Instant.now();
        var cutoffAt = Instant.now().minus(mfaProperty.totp().setup().pendingTtl());

        userService.confirmMfaTotp(userSeq, mfaConfirmDate, cutoffAt);
    }

    @Override
    public boolean verify(String secretKey, String code) {
        StowbaseAssert.throwIfNoText(secretKey, MfaErrorCode.MFA_SECRET_KEY_NOT_FOUND);
        return codeVerifier.isValidCode(secretKey, code);
    }
}
