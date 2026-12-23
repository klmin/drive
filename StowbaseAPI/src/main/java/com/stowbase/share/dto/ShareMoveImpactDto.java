package com.stowbase.share.dto;

import com.stowbase.resource.enums.ResourceType;

public record ShareMoveImpactDto(
        Integer sourceUserSeq,
        Long sourceResourceSeq,
        Integer destinationUserSeq,
        Long destinationResourceSeq,
        ResourceType resourceType,
        Boolean isDelete) {}
