package com.stowbase.resource.dto;

import com.stowbase.resource.enums.ResourceType;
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
