package com.stowbase.identity.superadmin.loginsetting.service;

import com.stowbase.identity.superadmin.loginsetting.dto.SuperAdminLoginSettingUpsertDto;

public interface SuperAdminLoginSettingService {
    void upsert(SuperAdminLoginSettingUpsertDto dto);

    void upsertEnforce(boolean isEnforced);
}
