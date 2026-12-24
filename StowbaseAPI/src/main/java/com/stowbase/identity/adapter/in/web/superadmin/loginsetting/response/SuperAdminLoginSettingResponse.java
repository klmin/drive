package com.stowbase.identity.adapter.in.web.superadmin.loginsetting.response;

import com.stowbase.identity.adapter.in.web.loginsetting.response.SsoProtocolConfigResponse;
import com.stowbase.identity.tenant.enums.LoginType;
import java.util.List;

public record SuperAdminLoginSettingResponse(
        Integer superAdminLoginSettingSeq,
        LoginType loginType,
        Boolean isEnforced,
        List<SsoProtocolConfigResponse> configs) {}
