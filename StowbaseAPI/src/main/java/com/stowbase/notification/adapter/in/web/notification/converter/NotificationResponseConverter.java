package com.stowbase.notification.adapter.in.web.notification.converter;

import com.stowbase.notification.adapter.in.web.notification.response.NotificationListResponse;
import com.stowbase.notification.data.NotificationData;
import java.util.List;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface NotificationResponseConverter {

    List<NotificationListResponse> toNotificationListResponse(List<NotificationData> list);
}
