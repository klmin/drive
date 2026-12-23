package com.stowbase.application.resource.command;

import com.stowbase.resource.enums.ResourceType;

public record ResourceExistsCommand
(
    Integer sharedByUserSeq,
    Long parentFolderSeq,
    String resourceName,
    ResourceType resourceType
)
{
}
