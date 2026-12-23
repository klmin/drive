package com.stowbase.auth.result;

import com.stowbase.api.v1.auth.enums.LoginType;

public record LoginConfigResult
(
    LoginType loginType,
    Integer ssoProviderSeq,
    String errorRedirectUrl
)
{
}
