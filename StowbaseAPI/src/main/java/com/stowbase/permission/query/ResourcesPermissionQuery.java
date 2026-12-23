package com.stowbase.permission.query;

import com.stowbase.partition.PartitionKey;
import lombok.Builder;
import lombok.Getter;

import java.util.List;

@Getter
@Builder
public class ResourcesPermissionQuery {
    private Integer userSeq;
    private List<PartitionKey> keys;
    private Boolean isDelete;
}
