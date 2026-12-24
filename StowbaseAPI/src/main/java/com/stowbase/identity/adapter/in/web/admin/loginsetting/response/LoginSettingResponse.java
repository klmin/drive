package com.stowbase.identity.adapter.in.web.admin.loginsetting.response;

import com.stowbase.identity.adapter.in.web.loginsetting.response.SsoProtocolConfigResponse;
import com.stowbase.identity.tenant.enums.LoginType;
import java.util.List;

public record LoginSettingResponse(
        LoginType loginType, String redirectUri, boolean superAdminEnforced, List<SsoProtocolConfigResponse> configs) {}
