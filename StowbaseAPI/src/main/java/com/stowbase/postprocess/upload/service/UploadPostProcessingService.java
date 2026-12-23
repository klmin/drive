package com.stowbase.postprocess.upload.service;

import com.stowbase.postprocess.upload.dto.SharingUploadNotifyDto;

public interface UploadPostProcessingService {
    void processSharedUploadAndNotify(SharingUploadNotifyDto dto);
}

