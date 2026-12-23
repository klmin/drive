package com.stowbase.notification.dto;

import com.stowbase.notification.event.enums.ActionType;
import java.time.Instant;
import java.util.List;
import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class NotificationWithEventSaveDto {
    private Long resourceSeq;
    private Integer sharedByUserSeq;
    private ActionType actionType;
    private List<Integer> targetUserSeqList;

    private String userName;
    private String folderName;
    private String fileName;
    private Integer usagePercentage;

    private Integer actorUserSeq;
    private Instant occurredDatetime;
    private Integer tenantSeq;
    private String tenantName;
}
