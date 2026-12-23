package com.stowbase.notification.planner.impl;

import com.stowbase.common.valid.StowbaseAssert;
import com.stowbase.notification.event.enums.ActionType;
import com.stowbase.notification.event.exception.NotificationEventErrorCode;
import com.stowbase.notification.payload.impl.FileUploadPayload;
import com.stowbase.notification.planner.NotificationPlanner;
import com.stowbase.notification.planner.dto.NotificationPlannerDto;
import com.stowbase.notification.planner.result.NotificationPlannerResult;
import org.springframework.stereotype.Component;

@Component
public class FileUploadPlanner implements NotificationPlanner {
    @Override
    public ActionType supports() {
        return ActionType.FILE_UPLOAD;
    }

    @Override
    public NotificationPlannerResult plan(NotificationPlannerDto dto) {
        StowbaseAssert.throwIfAnyNull(
                NotificationEventErrorCode.REQUIRED.getMessage(),
                dto.getUserName(),
                dto.getFolderName(),
                dto.getFileName());
        var notificationPayload = new FileUploadPayload(dto.getUserName(), dto.getFolderName(), dto.getFileName());
        return new NotificationPlannerResult(notificationPayload, dto.getTargetUserSeqList());
    }
}
