package com.stowbase.identity.superadmin.loginsetting.dto;

import com.stowbase.identity.tenant.enums.LoginType;
import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class SuperAdminLoginSettingUpsertDto {
    private LoginType loginType;
    private Boolean isEnforced;
}
