package com.stowbase.drive.resource.version.result;

import com.stowbase.drive.resource.version.data.ResourceVersionRowData;

public record ResourceVersionSaveResult(
        Long resourceVersionSeq,
        String resourceSaveName,
        Boolean isLimitExceeded,
        ResourceVersionRowData rollbackData) {}
