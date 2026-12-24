package com.stowbase.drive.application.share.info;

import com.stowbase.drive.resource.enums.ResourceType;

public record ShareLinkAccessInfo(
        Integer userSeq, Long resourceSeq, ResourceType resourceType, String redirectUrl, Boolean isPublicLink) {}
