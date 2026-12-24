package com.stowbase.drive.resource.query;

import com.stowbase.drive.resource.enums.ResourceType;
import lombok.Builder;
import lombok.Getter;

@Builder
@Getter
public class ResourceFindQuery {

    private Long resourceSeq;
    private Integer userSeq;
    private ResourceType resourceType;
    private Boolean isDelete;
}
