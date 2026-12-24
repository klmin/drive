package com.stowbase.drive.resource.query;

import java.time.Instant;
import lombok.Builder;
import lombok.Getter;

@Builder
@Getter
public class ResourceDeleteStateQuery {

    private Long resourceSeq;
    private Integer userSeq;
    private Boolean isDelete;
    private String fullPathSeq;
    private Integer updateUserSeq;
    private Instant updateDate;
}
