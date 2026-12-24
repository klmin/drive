package com.stowbase.drive.share.dto;

import com.stowbase.drive.resource.enums.ResourceType;

public record ShareMoveImpactDto(
        Integer sourceUserSeq,
        Long sourceResourceSeq,
        Integer destinationUserSeq,
        Long destinationResourceSeq,
        ResourceType resourceType,
        Boolean isDelete) {}
