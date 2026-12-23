package com.stowbase.resource.query;

import com.stowbase.partition.PartitionKey;
import lombok.Builder;
import lombok.Getter;

import java.util.List;

@Builder
@Getter
public class ResourceHierarchyPartitionKeysQuery {

    private List<PartitionKey> keys;
    private Boolean isDelete;
}
