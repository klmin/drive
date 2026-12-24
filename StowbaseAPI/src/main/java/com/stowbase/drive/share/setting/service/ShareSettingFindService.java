package com.stowbase.drive.share.setting.service;

import com.stowbase.drive.share.setting.data.ShareSettingData;

public interface ShareSettingFindService {
    ShareSettingData findGlobal();

    ShareSettingData findByTenant(int tenantSeq);
}
