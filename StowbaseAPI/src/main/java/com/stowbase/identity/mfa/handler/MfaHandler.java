package com.stowbase.identity.mfa.handler;

import com.stowbase.identity.mfa.result.MfaSetupResult;
import com.stowbase.identity.user.enums.MfaMethod;

public interface MfaHandler {

    MfaMethod supports();

    MfaSetupResult setup(Integer userSeq, String userId);

    void confirm(Integer userSeq, String code);

    boolean verify(String secretKey, String code);
}
