package com.stowbase.notification.payload.impl;

import com.stowbase.notification.payload.NotificationPayload;

public record PiiExposedPayload
(
    String fileName
)
    implements NotificationPayload
{
}
