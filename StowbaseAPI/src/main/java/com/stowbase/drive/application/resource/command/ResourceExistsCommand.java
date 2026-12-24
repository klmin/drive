package com.stowbase.drive.application.resource.command;

import com.stowbase.drive.resource.enums.ResourceType;

public record ResourceExistsCommand(
        Integer sharedByUserSeq, Long parentFolderSeq, String resourceName, ResourceType resourceType) {}
