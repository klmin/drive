package com.stowbase.postprocess.quota.service;

import com.stowbase.postprocess.quota.dto.QuotaStateChangeNotifyDto;
import com.stowbase.postprocess.quota.dto.QuotaStateTransferDto;

public interface QuotaPostProcessingService {
    void processQuotaIncreaseAndNotify(QuotaStateChangeNotifyDto dto);

    void processQuotaDecreaseAndNotify(QuotaStateChangeNotifyDto dto);

    void processQuotaMoveAndNotify(QuotaStateTransferDto dto);
}
