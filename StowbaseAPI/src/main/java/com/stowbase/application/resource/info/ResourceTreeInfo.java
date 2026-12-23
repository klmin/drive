package com.stowbase.application.resource.info;

import com.stowbase.resource.enums.ResourceType;

public record ResourceTreeInfo
(
    Long resourceSeq,
    String resourceName,
    Long parentFolderSeq,
    ResourceType resourceType
)
{
}
