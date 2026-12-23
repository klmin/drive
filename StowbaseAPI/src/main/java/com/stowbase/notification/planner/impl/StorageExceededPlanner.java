package com.stowbase.notification.planner.impl;

import com.stowbase.notification.event.enums.ActionType;
import com.stowbase.notification.event.exception.NotificationEventErrorCode;
import com.stowbase.notification.payload.impl.StorageExceededPayload;
import com.stowbase.notification.planner.NotificationPlanner;
import com.stowbase.notification.planner.dto.NotificationPlannerDto;
import com.stowbase.notification.planner.result.NotificationPlannerResult;
import com.stowbase.valid.StowbaseAssert;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class StorageExceededPlanner implements NotificationPlanner {
    @Override
    public ActionType supports() {
        return ActionType.STORAGE_EXCEEDED;
    }
    
    @Override
    public NotificationPlannerResult plan(NotificationPlannerDto dto) {
        StowbaseAssert.throwIfNull(dto.getSharedByUserSeq(), NotificationEventErrorCode.REQUIRED.getMessage());
        var notificationPayload = new StorageExceededPayload(true);
        return new NotificationPlannerResult(notificationPayload, List.of(dto.getSharedByUserSeq()));
    }
}
