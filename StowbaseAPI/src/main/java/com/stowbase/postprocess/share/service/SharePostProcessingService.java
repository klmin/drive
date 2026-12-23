package com.stowbase.postprocess.share.service;

import com.stowbase.postprocess.share.service.dto.*;

public interface SharePostProcessingService {
    void processSharedAndNotify(ShareNotifyDto dto);

    void processUnsharedAndNotify(UnshareNotifyDto dto);

    void processUnsharedByMoveAndNotify(UnshareLookupNotifyDto dto);

    void processDeletedUnsharedAndNotify(DeletedUnshareNotifyDto dto);

    void processShareTargetChangedAndNotify(ShareTargetChangeNotifyDto dto);
}
