package com.stowbase.api.v1.admin.loginsetting.response;

import com.stowbase.api.v1.common.loginsetting.response.SsoProtocolConfigResponse;
import com.stowbase.tenant.enums.LoginType;
import java.util.List;

public record LoginSettingResponse(
        LoginType loginType, String redirectUri, boolean superAdminEnforced, List<SsoProtocolConfigResponse> configs) {}
