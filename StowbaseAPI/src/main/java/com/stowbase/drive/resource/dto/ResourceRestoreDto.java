package com.stowbase.drive.resource.dto;

import com.stowbase.drive.resource.enums.ResourceType;
import lombok.Builder;
import lombok.Getter;

@Builder
@Getter
public class ResourceRestoreDto {
    private Long resourceSeq;
    private ResourceType resourceType;
    private Integer userSeq;
    private boolean parentExists;
}
