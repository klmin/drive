package com.stowbase.resource.data;

public record ResourceUsageSummaryData
(
    long totalBytes,
    long liveBytes,
    long trashBytes
)
{
}
