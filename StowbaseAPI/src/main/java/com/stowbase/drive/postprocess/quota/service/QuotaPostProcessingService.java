package com.stowbase.drive.postprocess.quota.service;

import com.stowbase.drive.postprocess.quota.dto.QuotaStateChangeNotifyDto;
import com.stowbase.drive.postprocess.quota.dto.QuotaStateTransferDto;

public interface QuotaPostProcessingService {
    void processQuotaIncreaseAndNotify(QuotaStateChangeNotifyDto dto);

    void processQuotaDecreaseAndNotify(QuotaStateChangeNotifyDto dto);

    void processQuotaMoveAndNotify(QuotaStateTransferDto dto);
}
