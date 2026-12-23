package com.stowbase.auth.result;

import com.stowbase.tenant.enums.LoginType;

public record LoginConfigResult(LoginType loginType, Integer ssoProviderSeq, String errorRedirectUrl) {}
