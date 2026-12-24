package com.stowbase.notification.adapter.in.web.notification.converter;

import com.stowbase.notification.adapter.in.web.notification.response.NotificationListResponse;
import com.stowbase.notification.data.NotificationData;
import com.stowbase.notification.resource.NotificationResource;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface NotificationResponseConverter {

    /** @param resource 리소스가 없는 알림(용량 경고 등)이거나 이미 지워졌으면 null */
    @Mapping(target = "resourceSeq", source = "notification.resourceSeq")
    @Mapping(target = "resourceType", source = "resource.type")
    @Mapping(target = "resourceName", source = "resource.name")
    @Mapping(target = "ext", source = "resource.ext")
    NotificationListResponse toNotificationListResponse(NotificationData notification, NotificationResource resource);
}
