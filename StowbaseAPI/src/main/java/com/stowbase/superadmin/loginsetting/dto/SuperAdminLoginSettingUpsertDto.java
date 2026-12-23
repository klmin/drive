package com.stowbase.superadmin.loginsetting.dto;

import com.stowbase.api.v1.auth.enums.LoginType;
import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class SuperAdminLoginSettingUpsertDto {
    private LoginType loginType;
    private Boolean isEnforced;
}
