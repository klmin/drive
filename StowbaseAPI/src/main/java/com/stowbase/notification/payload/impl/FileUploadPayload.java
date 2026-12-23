package com.stowbase.notification.payload.impl;

import com.stowbase.notification.payload.NotificationPayload;

public record FileUploadPayload
(
    String userName,
    String folderName,
    String fileName
)
    implements NotificationPayload
{

}
