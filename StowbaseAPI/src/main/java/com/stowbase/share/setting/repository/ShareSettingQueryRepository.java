package com.stowbase.share.setting.repository;

import com.stowbase.share.setting.data.ShareSettingData;

/** 읽기 전용(FindService 가 주입). {@link ShareSettingData} 조회 — JPQL 생성자 식 구현. */
public interface ShareSettingQueryRepository {
    ShareSettingData findGlobal();

    ShareSettingData findByTenant(int tenantSeq);
}
