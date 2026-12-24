package com.stowbase.identity.auth.result;

import com.stowbase.identity.tenant.enums.LoginType;

public record LoginConfigResult(LoginType loginType, Integer ssoProviderSeq, String errorRedirectUrl) {}
