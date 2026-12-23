package com.stowbase.resource.result;

import com.stowbase.resource.contract.ResourceBrief;

import java.time.Instant;
import java.util.List;

public record ResourceDeleteResult
(
        List<Long> deleteResourceSeqList,
        List<String> deleteKeys,
        long totalSizeByte,
        Instant occurredDatetime,
        List<ResourceBrief> resourceBriefs
)
{
}
