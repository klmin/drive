package com.stowbase.resource.result;

import java.time.Instant;

public record ResourceDeleteVersionResult
(
        String deleteResourceSaveName,
        Instant occurredDatetime
)
{
}
