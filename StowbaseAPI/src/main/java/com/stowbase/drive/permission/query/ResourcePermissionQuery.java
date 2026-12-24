package com.stowbase.drive.permission.query;

import com.stowbase.drive.partition.PartitionKey;
import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class ResourcePermissionQuery {
    private Integer userSeq;
    private PartitionKey key;
    private Boolean isDelete;
}
