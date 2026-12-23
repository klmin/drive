package com.stowbase.notification.command;

import com.stowbase.notification.entity.Notification;
import com.stowbase.notification.event.entity.NotificationEvent;

import java.util.List;

public record EventWithNotifications
(
    NotificationEvent notificationEvent,
    List<Notification> notifications
)
{
}
