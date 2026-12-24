package com.stowbase.identity.adapter.in.web.superadmin.loginsetting.request;

import com.stowbase.identity.sso.provider.enums.SsoProviderScope;
import com.stowbase.identity.tenant.enums.LoginType;

public record SuperAdminLoginSettingRequest(SsoProviderScope s, LoginType l) {}
