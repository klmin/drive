package com.stowbase.notification.dto;

import java.time.Instant;
import lombok.Builder;
import lombok.Getter;

@Builder
@Getter
public class NotificationReadDto {
    private Long notificationSeq;
    private Integer userSeq;
    private Boolean isRead;
    private Instant readDatetime;
}
