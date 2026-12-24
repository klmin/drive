package com.stowbase.drive.postprocess.upload.service;

import com.stowbase.drive.postprocess.upload.dto.SharingUploadNotifyDto;

public interface UploadPostProcessingService {
    void processSharedUploadAndNotify(SharingUploadNotifyDto dto);
}
