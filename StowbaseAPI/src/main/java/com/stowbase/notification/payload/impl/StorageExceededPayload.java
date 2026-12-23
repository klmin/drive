package com.stowbase.notification.payload.impl;

import com.stowbase.notification.payload.NotificationPayload;

public record StorageExceededPayload
(
    boolean exceeded
)
    implements NotificationPayload
{
}
