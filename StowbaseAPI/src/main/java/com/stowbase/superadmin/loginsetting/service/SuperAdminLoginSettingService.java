package com.stowbase.superadmin.loginsetting.service;

import com.stowbase.superadmin.loginsetting.dto.SuperAdminLoginSettingUpsertDto;

public interface SuperAdminLoginSettingService {
    void upsert(SuperAdminLoginSettingUpsertDto dto);

    void upsertEnforce(boolean isEnforced);
}
