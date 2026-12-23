package com.stowbase.notification.payload.impl;

import com.stowbase.notification.payload.NotificationPayload;

public record UnsharedPayload
(
    String userName,
    String fileName,
    Integer tenantSeq,
    String tenantName
)
    implements NotificationPayload
{
}
