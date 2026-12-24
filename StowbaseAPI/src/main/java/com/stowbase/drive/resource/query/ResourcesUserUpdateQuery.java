package com.stowbase.drive.resource.query;

import java.time.Instant;
import java.util.List;
import lombok.Builder;
import lombok.Getter;

@Builder
@Getter
public class ResourcesUserUpdateQuery {

    private Integer userSeq;
    private Integer changeUserSeq;
    private List<Long> resourceSeqList;
    private Integer updateUserSeq;
    private Instant updateDate;
}
