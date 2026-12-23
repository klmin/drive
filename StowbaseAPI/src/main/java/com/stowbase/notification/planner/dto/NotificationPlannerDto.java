package com.stowbase.notification.planner.dto;

import java.util.List;
import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class NotificationPlannerDto {
    private Integer sharedByUserSeq;
    private String userName;
    private String folderName;
    private String fileName;
    private Integer usagePercentage;
    private List<Integer> targetUserSeqList;
    private Integer tenantSeq;
    private String tenantName;
}
