package com.stowbase.drive.permission.query;

import com.stowbase.drive.partition.PartitionKey;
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
