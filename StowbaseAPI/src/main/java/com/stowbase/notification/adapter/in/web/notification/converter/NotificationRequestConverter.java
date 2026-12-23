package com.stowbase.notification.adapter.in.web.notification.converter;

import com.stowbase.common.page.query.CursorPaginationQuery;
import com.stowbase.common.page.request.CursorPagingRequest;
import com.stowbase.notification.adapter.in.web.notification.request.NotificationListRequest;
import com.stowbase.notification.dto.NotificationAllReadDto;
import com.stowbase.notification.dto.NotificationReadDto;
import com.stowbase.notification.query.NotificationListQuery;
import java.time.Instant;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(
        componentModel = "spring",
        imports = {CursorPaginationQuery.class})
public interface NotificationRequestConverter {

    @Mapping(
            target = "page",
            expression =
                    "java(CursorPaginationQuery.of(pagingRequest.cv(), pagingRequest.ci(), pagingRequest.ct(), pagingRequest.ps()))")
    @Mapping(target = "isRead", source = "request.ir")
    NotificationListQuery toNotificationListQuery(
            NotificationListRequest request, CursorPagingRequest pagingRequest, int userSeq);

    NotificationAllReadDto toNotificationAllReadDto(Integer userSeq, boolean isRead, Instant readDatetime);

    @Mapping(target = "isRead", constant = "true")
    @Mapping(target = "readDatetime", expression = "java(java.time.Instant.now())")
    NotificationReadDto toMarkReadDto(Long notificationSeq, int userSeq);

    @Mapping(target = "isRead", constant = "false")
    @Mapping(target = "readDatetime", ignore = true)
    NotificationReadDto toMarkUnreadDto(Long notificationSeq, int userSeq);
}
