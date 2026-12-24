package com.stowbase.api.v1.superadmin.loginsetting.response;

import com.stowbase.api.v1.common.loginsetting.response.SsoProtocolConfigResponse;
import com.stowbase.tenant.enums.LoginType;
import java.util.List;

public record SuperAdminLoginSettingResponse(
        Integer superAdminLoginSettingSeq,
        LoginType loginType,
        Boolean isEnforced,
        List<SsoProtocolConfigResponse> configs) {}
