package com.stowbase.drive.recent.dto;

import java.time.Instant;
import lombok.Builder;
import lombok.Getter;

@Builder
@Getter
public class RecentSaveDto {
    private Integer userSeq;
    private Long resourceSeq;
    private Integer sharedByUserSeq;
    private Instant updateDate;
}
