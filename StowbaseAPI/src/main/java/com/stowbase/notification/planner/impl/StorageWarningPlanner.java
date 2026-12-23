package com.stowbase.notification.planner.impl;

import com.stowbase.notification.payload.impl.StorageWarningPayload;
import com.stowbase.notification.planner.result.NotificationPlannerResult;
import com.stowbase.notification.planner.dto.NotificationPlannerDto;
import com.stowbase.notification.planner.NotificationPlanner;
import com.stowbase.notification.event.enums.ActionType;
import com.stowbase.notification.event.exception.NotificationEventErrorCode;
import com.stowbase.valid.StowbaseAssert;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class StorageWarningPlanner implements NotificationPlanner {
    @Override
    public ActionType supports() {
        return ActionType.STORAGE_WARNING;
    }
    
    @Override
    public NotificationPlannerResult plan(NotificationPlannerDto dto) {
        StowbaseAssert.throwIfNull(dto.getUsagePercentage(), NotificationEventErrorCode.REQUIRED.getMessage());
        var notificationPayload = new StorageWarningPayload(dto.getUsagePercentage());
        return new NotificationPlannerResult(notificationPayload, List.of(dto.getSharedByUserSeq()));
    }
}
