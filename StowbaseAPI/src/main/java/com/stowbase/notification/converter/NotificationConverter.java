package com.stowbase.notification.converter;

import com.stowbase.notification.dto.NotificationWithEventSaveDto;
import com.stowbase.notification.entity.Notification;
import com.stowbase.notification.planner.dto.NotificationPlannerDto;
import com.stowbase.notification.query.NotificationReadStateFindQuery;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface NotificationConverter {
    
    NotificationPlannerDto toNotificationPlannerDto(NotificationWithEventSaveDto dto);
    
    @Mapping(target = "isRead", constant = "false")
    Notification toSaveNotification(Integer userSeq, Long notificationEventSeq, Integer registerUserSeq);
    
    NotificationReadStateFindQuery toNotificationReadStateFindQuery(Integer userSeq, boolean isRead);
}
