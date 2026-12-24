package com.stowbase.notification.planner.impl;

import com.stowbase.common.valid.StowbaseAssert;
import com.stowbase.notification.event.enums.ActionType;
import com.stowbase.notification.event.exception.NotificationEventErrorCode;
import com.stowbase.notification.payload.impl.UnsharedPayload;
import com.stowbase.notification.planner.NotificationPlanner;
import com.stowbase.notification.planner.dto.NotificationPlannerDto;
import com.stowbase.notification.planner.result.NotificationPlannerResult;
import org.springframework.stereotype.Component;

@Component
public class UnsharedPlanner implements NotificationPlanner {
    @Override
    public ActionType supports() {
        return ActionType.UNSHARED;
    }

    @Override
    public NotificationPlannerResult plan(NotificationPlannerDto dto) {
        StowbaseAssert.throwIfAnyNoText(
                NotificationEventErrorCode.REQUIRED.getMessage(), dto.getUserName(), dto.getFileName());
        var notificationPayload =
                new UnsharedPayload(dto.getUserName(), dto.getFileName(), dto.getTenantSeq(), dto.getTenantName());
        return new NotificationPlannerResult(notificationPayload, dto.getTargetUserSeqList());
    }
}
