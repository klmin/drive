package com.stowbase.permission.query;

import com.stowbase.partition.PartitionKey;
import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class ResourcePermissionQuery {
    private Integer userSeq;
    private PartitionKey key;
    private Boolean isDelete;
}
