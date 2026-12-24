package com.stowbase.drive.application.resource.info;

import com.stowbase.drive.resource.enums.ResourceType;

public record ResourceTreeInfo(
        Long resourceSeq, String resourceName, Long parentFolderSeq, ResourceType resourceType) {}
