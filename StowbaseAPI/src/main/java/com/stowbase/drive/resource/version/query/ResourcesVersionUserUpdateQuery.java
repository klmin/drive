package com.stowbase.drive.resource.version.query;

import java.time.Instant;
import java.util.List;
import lombok.Builder;
import lombok.Getter;

@Builder
@Getter
public class ResourcesVersionUserUpdateQuery {

    private Integer userSeq;
    private List<Long> resourceSeqList;
    private Integer changeUserSeq;
    private Integer updateUserSeq;
    private Instant updateDate;
}
