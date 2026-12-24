package com.stowbase.drive.resource.version.query;

import com.stowbase.drive.resource.version.enums.ResourceVersionStatus;
import java.time.Instant;
import lombok.Builder;
import lombok.Getter;

@Builder
@Getter
public class ResourceVersionNumberQuery {

    private Long resourceSeq;
    private Integer userSeq;
    private Integer versionNumber;
    private Integer tempOffset;
    private ResourceVersionStatus status;
    private Integer updateUserSeq;
    private Instant updateDate;
}
