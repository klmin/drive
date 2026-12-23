package com.stowbase.notification.dto;

import java.time.Instant;
import lombok.Builder;
import lombok.Getter;

@Builder
@Getter
public class NotificationAllReadDto {
    private Integer userSeq;
    private Boolean isRead;
    private Instant readDatetime;
}
