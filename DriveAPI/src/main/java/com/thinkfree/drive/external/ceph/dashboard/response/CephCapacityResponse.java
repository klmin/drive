package com.thinkfree.drive.external.ceph.dashboard.response;

import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record CephCapacityResponse
(
    long totalAvailBytes,
    long totalBytes,
    long totalUsedRawBytes
)
{
}
