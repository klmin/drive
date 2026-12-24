package com.stowbase.drive.resource.version.result;

import com.stowbase.drive.resource.version.data.ResourceVersionRowData;

public record ResourceVersionLimitResult(boolean isLimitExceeded, ResourceVersionRowData deletedVersion) {}
