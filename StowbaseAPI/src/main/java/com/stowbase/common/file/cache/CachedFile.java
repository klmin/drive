package com.stowbase.common.file.cache;

public record CachedFile
(
    byte[] bytes,
    String contentType,
    long length
)
{
}
