package com.stowbase.identity.superadmin.loginsetting.repository;

import com.stowbase.identity.superadmin.loginsetting.entity.SuperAdminLoginSetting;

/** 쓰기(Service 가 주입). 읽기는 {@link SuperAdminLoginSettingQueryRepository}. */
public interface SuperAdminLoginSettingRepository {
    int upsert(SuperAdminLoginSetting entity);

    int upsertEnforce(SuperAdminLoginSetting entity);
}
