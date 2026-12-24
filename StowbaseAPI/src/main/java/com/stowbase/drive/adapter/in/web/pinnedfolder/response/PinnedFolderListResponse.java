package com.stowbase.drive.adapter.in.web.pinnedfolder.response;

import com.stowbase.drive.resource.enums.ResourceType;

public record PinnedFolderListResponse(
        Long pinnedFolderSeq,
        Long resourceSeq,
        Integer sharedByUserSeq,
        String resourceName,
        ResourceType resourceType) {}
