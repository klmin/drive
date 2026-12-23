package com.stowbase.notification.planner.result;

import com.stowbase.notification.payload.NotificationPayload;

import java.util.List;

public record NotificationPlannerResult
(
    NotificationPayload payload,
    List<Integer> recipients
)
{
}
