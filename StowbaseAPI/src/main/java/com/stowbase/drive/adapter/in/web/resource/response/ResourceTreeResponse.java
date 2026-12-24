package com.stowbase.drive.adapter.in.web.resource.response;

import com.stowbase.drive.resource.enums.ResourceType;

public record ResourceTreeResponse(
        Long resourceSeq, String resourceName, Long parentFolderSeq, ResourceType resourceType) {}
