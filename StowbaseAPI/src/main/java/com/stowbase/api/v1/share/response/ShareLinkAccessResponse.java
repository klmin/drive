package com.stowbase.api.v1.share.response;

import com.stowbase.resource.enums.ResourceType;

public record ShareLinkAccessResponse
(
    Integer userSeq,
    Long resourceSeq,
    ResourceType resourceType,
    String redirectUrl,
    Boolean isPublicLink
)
{
}
