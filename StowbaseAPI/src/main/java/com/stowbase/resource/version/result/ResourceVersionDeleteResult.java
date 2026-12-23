package com.stowbase.resource.version.result;

public record ResourceVersionDeleteResult
(
        Long resourceVersionSeq,
        String resourceSaveName,
        Long sizeByte,
        Integer versionNumber
)
{
}
