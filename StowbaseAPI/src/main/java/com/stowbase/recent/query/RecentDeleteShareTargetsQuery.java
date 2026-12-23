package com.stowbase.recent.query;

import com.stowbase.partition.PartitionKey;
import java.util.List;
import lombok.Builder;
import lombok.Getter;

@Builder
@Getter
public class RecentDeleteShareTargetsQuery {
    private Integer sharedByUserSeq;
    private List<PartitionKey> keys;
}
