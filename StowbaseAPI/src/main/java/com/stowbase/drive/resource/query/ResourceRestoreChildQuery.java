package com.stowbase.drive.resource.query;

import java.time.Instant;
import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class ResourceRestoreChildQuery {

    private Long resourceSeq;
    private Integer userSeq;
    private String oldFullPath;
    private String newFullPath;
    private String oldFullPathSeq;
    private String newFullPathSeq;
    private Integer updateUserSeq;
    private Instant updateDate;
}
