package com.stowbase.api.v1.pinnedfolder.response;

import com.stowbase.resource.enums.ResourceType;

public record PinnedFolderListResponse(
        Long pinnedFolderSeq,
        Long resourceSeq,
        Integer sharedByUserSeq,
        String resourceName,
        ResourceType resourceType) {}
