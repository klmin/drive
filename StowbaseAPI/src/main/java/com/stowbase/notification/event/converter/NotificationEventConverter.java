package com.stowbase.notification.event.converter;

import com.stowbase.notification.dto.NotificationWithEventSaveDto;
import com.stowbase.notification.event.dto.NotificationEventSaveDto;
import com.stowbase.notification.event.entity.NotificationEvent;
import com.stowbase.notification.payload.NotificationPayload;
import com.stowbase.objectmapper.util.ObjectMapperUtil;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring", uses = ObjectMapperUtil.class)
public interface NotificationEventConverter {
    NotificationEventSaveDto notificationEventToSaveDto(NotificationWithEventSaveDto dto, NotificationPayload payload);
    
    @Mapping(target = "description", source = "payload", qualifiedByName = "writeValueAsString")
    @Mapping(target = "registerUserSeq", source = "actorUserSeq")
    NotificationEvent toSaveNotification(NotificationEventSaveDto dto);
}
