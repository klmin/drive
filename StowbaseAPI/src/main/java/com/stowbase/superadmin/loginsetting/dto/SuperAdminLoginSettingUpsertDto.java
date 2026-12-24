package com.stowbase.superadmin.loginsetting.dto;

import com.stowbase.tenant.enums.LoginType;
import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class SuperAdminLoginSettingUpsertDto {
    private LoginType loginType;
    private Boolean isEnforced;
}
