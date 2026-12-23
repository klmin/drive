package com.stowbase.notification.planner;

import com.stowbase.notification.event.enums.ActionType;
import com.stowbase.notification.planner.dto.NotificationPlannerDto;
import com.stowbase.notification.planner.result.NotificationPlannerResult;

public interface NotificationPlanner {
    ActionType supports();

    NotificationPlannerResult plan(NotificationPlannerDto command);
}
