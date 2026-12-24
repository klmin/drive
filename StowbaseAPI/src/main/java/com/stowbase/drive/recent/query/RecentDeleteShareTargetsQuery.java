package com.stowbase.drive.recent.query;

import com.stowbase.drive.partition.PartitionKey;
import java.util.List;
import lombok.Builder;
import lombok.Getter;

@Builder
@Getter
public class RecentDeleteShareTargetsQuery {
    private Integer sharedByUserSeq;
    private List<PartitionKey> keys;
}
