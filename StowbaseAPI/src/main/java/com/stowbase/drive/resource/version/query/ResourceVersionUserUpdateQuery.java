package com.stowbase.drive.resource.version.query;

import java.time.Instant;
import lombok.Builder;
import lombok.Getter;

@Builder
@Getter
public class ResourceVersionUserUpdateQuery {

    private Integer userSeq;
    private Long resourceSeq;
    private Integer changeUserSeq;
    private Integer updateUserSeq;
    private Instant updateDate;
}
