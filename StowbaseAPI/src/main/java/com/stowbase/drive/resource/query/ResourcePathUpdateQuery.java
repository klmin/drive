package com.stowbase.drive.resource.query;

import java.time.Instant;
import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class ResourcePathUpdateQuery {

    private Long resourceSeq;
    private Integer userSeq;
    private Integer changeUserSeq;
    private String oldFullPath;
    private String newFullPath;
    private String oldFullPathSeq;
    private String newFullPathSeq;
    private Boolean isDelete;
    private Integer updateUserSeq;
    private Instant updateDate;
}
