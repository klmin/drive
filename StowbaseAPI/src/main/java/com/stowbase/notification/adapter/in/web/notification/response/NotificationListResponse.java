package com.stowbase.notification.adapter.in.web.notification.response;

import com.fasterxml.jackson.annotation.JsonRawValue;
import com.stowbase.common.annotation.StowbaseDateTimeFormat;
import com.stowbase.drive.resource.enums.ResourceType;
import com.stowbase.notification.event.enums.ActionType;
import java.time.Instant;

public record NotificationListResponse(
        Long notificationSeq,
        Integer sharedByUserSeq,
        ResourceType resourceType,
        Long resourceSeq,
        String resourceName,
        String ext,
        ActionType actionType,
        @JsonRawValue String description,
        Boolean isRead,
        Integer registerUserSeq,
        @StowbaseDateTimeFormat Instant registerDate) {}
