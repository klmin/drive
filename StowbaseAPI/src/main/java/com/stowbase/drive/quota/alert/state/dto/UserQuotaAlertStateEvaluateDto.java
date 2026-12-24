package com.stowbase.drive.quota.alert.state.dto;

import java.time.Instant;
import lombok.Builder;
import lombok.Getter;

@Builder
@Getter
public class UserQuotaAlertStateEvaluateDto {
    private Integer userSeq;
    private Instant occurredDatetime;
    private Integer actorUserSeq;
}
