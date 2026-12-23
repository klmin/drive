package com.stowbase.notification.planner.impl;

import com.stowbase.common.valid.StowbaseAssert;
import com.stowbase.notification.event.enums.ActionType;
import com.stowbase.notification.event.exception.NotificationEventErrorCode;
import com.stowbase.notification.payload.impl.StorageExceededPayload;
import com.stowbase.notification.planner.NotificationPlanner;
import com.stowbase.notification.planner.dto.NotificationPlannerDto;
import com.stowbase.notification.planner.result.NotificationPlannerResult;
import java.util.List;
import org.springframework.stereotype.Component;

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
