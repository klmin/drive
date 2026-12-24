package com.stowbase.notification.planner.impl;

import com.stowbase.common.valid.StowbaseAssert;
import com.stowbase.notification.event.enums.ActionType;
import com.stowbase.notification.event.exception.NotificationEventErrorCode;
import com.stowbase.notification.payload.impl.PiiExposedPayload;
import com.stowbase.notification.planner.NotificationPlanner;
import com.stowbase.notification.planner.dto.NotificationPlannerDto;
import com.stowbase.notification.planner.result.NotificationPlannerResult;
import org.springframework.stereotype.Component;

/** 이미 회사 밖으로 공유된 위치의 파일에서 고위험 민감정보를 찾았다 — 받는 사람(파일 주인)은 호출부가 정한다 */
@Component
public class PiiExposedPlanner implements NotificationPlanner {
    @Override
    public ActionType supports() {
        return ActionType.PII_EXPOSED;
    }

    @Override
    public NotificationPlannerResult plan(NotificationPlannerDto dto) {
        StowbaseAssert.throwIfNull(dto.getFileName(), NotificationEventErrorCode.REQUIRED.getMessage());
        return new NotificationPlannerResult(new PiiExposedPayload(dto.getFileName()), dto.getTargetUserSeqList());
    }
}
