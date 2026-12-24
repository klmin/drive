package com.stowbase.notification.adapter.in.web.notification.usecase;

import com.stowbase.common.page.CursorApiPage;
import com.stowbase.common.page.request.CursorPagingRequest;
import com.stowbase.common.page.response.CursorPaginationResponse;
import com.stowbase.notification.adapter.in.web.notification.converter.NotificationRequestConverter;
import com.stowbase.notification.adapter.in.web.notification.converter.NotificationResponseConverter;
import com.stowbase.notification.adapter.in.web.notification.request.NotificationListRequest;
import com.stowbase.notification.adapter.in.web.notification.response.NotificationListResponse;
import com.stowbase.notification.adapter.in.web.notification.response.NotificationReadResponse;
import com.stowbase.notification.data.NotificationData;
import com.stowbase.notification.resource.NotificationResource;
import com.stowbase.notification.resource.NotificationResourceFinder;
import com.stowbase.notification.service.NotificationFindService;
import com.stowbase.notification.service.NotificationService;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class NotificationUseCase {

    private final NotificationRequestConverter notificationRequestConverter;
    private final NotificationResponseConverter notificationResponseConverter;
    private final NotificationFindService notificationFindService;
    private final NotificationService notificationService;
    private final NotificationResourceFinder notificationResourceFinder;

    public CursorPaginationResponse<NotificationListResponse> findAllCursorPaginated(
            NotificationListRequest request, CursorPagingRequest pagingRequest, int userSeq) {
        var notificationListQuery =
                notificationRequestConverter.toNotificationListQuery(request, pagingRequest, userSeq);
        var notifications = notificationFindService.findAll(notificationListQuery);
        var resources = findResources(notifications);
        var response = notifications.stream()
                .map(notification -> notificationResponseConverter.toNotificationListResponse(
                        notification, resources.get(notification.resourceKey())))
                .toList();
        var page =
                CursorApiPage.of(notifications, pagingRequest.ps(), null, NotificationData::getNotificationSeq, null);
        return CursorPaginationResponse.of(response, page);
    }

    private Map<NotificationResource.Key, NotificationResource> findResources(List<NotificationData> notifications) {
        var keys = notifications.stream()
                .map(NotificationData::resourceKey)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        return notificationResourceFinder.findAll(keys).stream()
                .collect(Collectors.toMap(NotificationResource::key, Function.identity()));
    }

    public int countUnread(int userSeq) {
        return notificationService.countUnread(userSeq).unreadCount();
    }

    public void markAllAsRead(int userSeq) {
        var notificationAllReadDto =
                notificationRequestConverter.toNotificationAllReadDto(userSeq, true, Instant.now());
        notificationService.markAllAsRead(notificationAllReadDto);
    }

    public NotificationReadResponse markAsReadAndGetUnreadCount(Long notificationSeq, int userSeq) {
        var notificationReadDto = notificationRequestConverter.toMarkReadDto(notificationSeq, userSeq);
        var result = notificationService.applyReadStateAndCountUnread(notificationReadDto);
        return new NotificationReadResponse(result.unreadCount());
    }

    public NotificationReadResponse markAsUnreadAndGetUnreadCount(Long notificationSeq, int userSeq) {
        var notificationReadDto = notificationRequestConverter.toMarkUnreadDto(notificationSeq, userSeq);
        var result = notificationService.applyReadStateAndCountUnread(notificationReadDto);
        return new NotificationReadResponse(result.unreadCount());
    }
}
