package com.stowbase.permission.query;

import com.stowbase.partition.PartitionKey;
import java.util.List;
import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class ResourcesPermissionQuery {
    private Integer userSeq;
    private List<PartitionKey> keys;
    private Boolean isDelete;
}
