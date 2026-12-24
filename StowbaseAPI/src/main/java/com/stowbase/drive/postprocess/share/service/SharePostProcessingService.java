package com.stowbase.drive.postprocess.share.service;

import com.stowbase.drive.postprocess.share.service.dto.DeletedUnshareNotifyDto;
import com.stowbase.drive.postprocess.share.service.dto.ShareNotifyDto;
import com.stowbase.drive.postprocess.share.service.dto.ShareTargetChangeNotifyDto;
import com.stowbase.drive.postprocess.share.service.dto.UnshareLookupNotifyDto;
import com.stowbase.drive.postprocess.share.service.dto.UnshareNotifyDto;

public interface SharePostProcessingService {
    void processSharedAndNotify(ShareNotifyDto dto);

    void processUnsharedAndNotify(UnshareNotifyDto dto);

    void processUnsharedByMoveAndNotify(UnshareLookupNotifyDto dto);

    void processDeletedUnsharedAndNotify(DeletedUnshareNotifyDto dto);

    void processShareTargetChangedAndNotify(ShareTargetChangeNotifyDto dto);
}
