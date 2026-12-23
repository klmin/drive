package com.stowbase.resource.query;

import com.stowbase.partition.PartitionKey;
import java.util.List;
import lombok.Builder;
import lombok.Getter;

@Builder
@Getter
public class ResourceHierarchyPartitionKeysQuery {

    private List<PartitionKey> keys;
    private Boolean isDelete;
}
