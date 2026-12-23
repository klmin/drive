package com.stowbase.mfa.handler;

import com.stowbase.mfa.result.MfaSetupResult;
import com.stowbase.user.enums.MfaMethod;

public interface MfaHandler {

    MfaMethod supports();

    MfaSetupResult setup(Integer userSeq, String userId);

    void confirm(Integer userSeq, String code);

    boolean verify(String secretKey, String code);
}
