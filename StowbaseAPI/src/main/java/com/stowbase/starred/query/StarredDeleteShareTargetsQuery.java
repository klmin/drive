package com.stowbase.starred.query;

import com.stowbase.partition.PartitionKey;
import lombok.Builder;
import lombok.Getter;

import java.util.List;

@Builder
@Getter
public class StarredDeleteShareTargetsQuery {
    private Integer sharedByUserSeq;
    private List<PartitionKey> keys;
}
