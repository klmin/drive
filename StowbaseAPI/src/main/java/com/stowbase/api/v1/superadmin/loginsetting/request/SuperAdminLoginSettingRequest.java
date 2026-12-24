package com.stowbase.api.v1.superadmin.loginsetting.request;

import com.stowbase.sso.provider.enums.SsoProviderScope;
import com.stowbase.tenant.enums.LoginType;

public record SuperAdminLoginSettingRequest(SsoProviderScope s, LoginType l) {}
