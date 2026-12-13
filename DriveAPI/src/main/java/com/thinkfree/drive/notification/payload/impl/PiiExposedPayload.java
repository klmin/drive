package com.thinkfree.drive.notification.payload.impl;

import com.thinkfree.drive.notification.payload.NotificationPayload;

public record PiiExposedPayload
(
    String fileName
)
    implements NotificationPayload
{
}
