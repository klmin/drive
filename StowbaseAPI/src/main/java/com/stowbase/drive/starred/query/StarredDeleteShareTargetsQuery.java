package com.stowbase.drive.starred.query;

import com.stowbase.drive.partition.PartitionKey;
import java.util.List;
import lombok.Builder;
import lombok.Getter;

@Builder
@Getter
public class StarredDeleteShareTargetsQuery {
    private Integer sharedByUserSeq;
    private List<PartitionKey> keys;
}
