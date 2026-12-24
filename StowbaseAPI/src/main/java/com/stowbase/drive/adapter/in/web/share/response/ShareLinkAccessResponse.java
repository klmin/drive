package com.stowbase.drive.adapter.in.web.share.response;

import com.stowbase.drive.resource.enums.ResourceType;

public record ShareLinkAccessResponse(
        Integer userSeq, Long resourceSeq, ResourceType resourceType, String redirectUrl, Boolean isPublicLink) {}
