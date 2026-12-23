package com.stowbase.postprocess.quota.dto;

import java.time.Instant;
import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class QuotaStateChangeNotifyDto {
    private Integer userSeq;
    private Integer actorUserSeq;
    private Instant occurredDatetime;
}
