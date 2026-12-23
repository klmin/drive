package com.stowbase.application.share.info;

import com.stowbase.resource.enums.ResourceType;

public record ShareLinkAccessInfo
(
    Integer userSeq,
    Long resourceSeq,
    ResourceType resourceType,
    String redirectUrl,
    Boolean isPublicLink
)
{
}
