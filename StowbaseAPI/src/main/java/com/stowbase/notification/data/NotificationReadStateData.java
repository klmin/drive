package com.stowbase.notification.data;

import lombok.Builder;
import lombok.Getter;

@Builder
@Getter
public class NotificationReadStateData {
    private Integer readStateCount;
}
