package com.stowbase.share.setting.service;

import com.stowbase.share.setting.data.ShareSettingData;

public interface ShareSettingFindService {
    ShareSettingData findGlobal();

    ShareSettingData findByTenant(int tenantSeq);
}
