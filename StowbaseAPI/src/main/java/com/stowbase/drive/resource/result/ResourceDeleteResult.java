package com.stowbase.drive.resource.result;

import com.stowbase.drive.resource.contract.ResourceBrief;
import java.time.Instant;
import java.util.List;

public record ResourceDeleteResult(
        List<Long> deleteResourceSeqList,
        List<String> deleteKeys,
        long totalSizeByte,
        Instant occurredDatetime,
        List<ResourceBrief> resourceBriefs) {}
