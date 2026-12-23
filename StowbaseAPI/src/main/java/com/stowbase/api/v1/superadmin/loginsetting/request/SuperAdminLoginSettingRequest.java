package com.stowbase.api.v1.superadmin.loginsetting.request;

import com.stowbase.api.v1.auth.enums.LoginType;
import com.stowbase.sso.provider.enums.SsoProviderScope;

public record SuperAdminLoginSettingRequest
(
    SsoProviderScope s,
    LoginType l
)
{
}
