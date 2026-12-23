package com.stowbase.notification.payload.impl;

import com.stowbase.notification.payload.NotificationPayload;

public record StorageWarningPayload
(
    int usagePercentage
)
    implements NotificationPayload
{
}
