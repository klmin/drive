package com.stowbase.resource.dto;

import com.stowbase.resource.enums.NameConflictPolicy;
import com.stowbase.resource.enums.ResourceType;
import lombok.Builder;
import lombok.Getter;

@Builder
@Getter
public class ResourceRenameDto {
    
    private Long resourceSeq;
    private Integer userSeq;
    private ResourceType resourceType;
    private String resourceName;
    private String originalFileName;
    private Boolean isDelete;
    private Integer copyNumber;
    private String baseFileName;
    private boolean copyFile;
    private String originalFileNameWithoutExt;
    private String ext;
    private NameConflictPolicy nameConflictPolicy;
    
    
    
}
