package com.stowbase.api.v1.resource.response;

import com.stowbase.resource.enums.ResourceType;

public record ResourceTreeResponse
(
    Long resourceSeq,
    String resourceName,
    Long parentFolderSeq,
    ResourceType resourceType
)
{
}
