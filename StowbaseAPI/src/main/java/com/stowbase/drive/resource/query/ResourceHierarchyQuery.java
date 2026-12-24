package com.stowbase.drive.resource.query;

import com.stowbase.drive.resource.enums.ResourceType;
import java.util.List;
import lombok.Builder;
import lombok.Getter;

@Builder
@Getter
public class ResourceHierarchyQuery {

    private List<Long> resourceSeqList;
    private Integer userSeq;
    private ResourceType resourceType;
    private Boolean isDelete;
}
