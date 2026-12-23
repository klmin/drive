package com.stowbase.resource.version.result;

import com.stowbase.resource.version.data.ResourceVersionRowData;

public record ResourceVersionLimitResult
(
        boolean isLimitExceeded,
        ResourceVersionRowData deletedVersion
)
{
}
