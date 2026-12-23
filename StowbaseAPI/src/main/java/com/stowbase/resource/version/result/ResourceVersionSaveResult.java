package com.stowbase.resource.version.result;

import com.stowbase.resource.version.data.ResourceVersionRowData;

public record ResourceVersionSaveResult(
        Long resourceVersionSeq,
        String resourceSaveName,
        Boolean isLimitExceeded,
        ResourceVersionRowData rollbackData) {}
