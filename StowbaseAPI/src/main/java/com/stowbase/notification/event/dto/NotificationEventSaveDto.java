package com.stowbase.notification.event.dto;

import com.stowbase.notification.event.enums.ActionType;
import com.stowbase.notification.payload.NotificationPayload;
import lombok.Builder;
import lombok.Getter;

import java.time.Instant;

@Getter
@Builder
public class NotificationEventSaveDto {
    
    private Long resourceSeq;
    private Integer sharedByUserSeq;
    private ActionType actionType;
    private NotificationPayload payload;
    private Integer actorUserSeq;
    private Instant occurredDatetime;
   
}
