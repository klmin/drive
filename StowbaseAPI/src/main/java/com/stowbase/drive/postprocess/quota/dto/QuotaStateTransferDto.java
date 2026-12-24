package com.stowbase.drive.postprocess.quota.dto;

import java.time.Instant;
import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class QuotaStateTransferDto {
    private Integer userSeq;
    private Integer targetUserSeq;
    private Integer actorUserSeq;
    private Instant occurredDatetime;
}
