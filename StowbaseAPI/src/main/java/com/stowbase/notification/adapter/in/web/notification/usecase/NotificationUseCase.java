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
import com.stowbase.notification.service.NotificationFindService;
import com.stowbase.notification.service.NotificationService;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class NotificationUseCase {

    private final NotificationRequestConverter notificationRequestConverter;
    private final NotificationResponseConverter notificationResponseConverter;
    private final NotificationFindService notificationFindService;
    private final NotificationService notificationService;

    public CursorPaginationResponse<NotificationListResponse> findAllCursorPaginated(
            NotificationListRequest request, CursorPagingRequest pagingRequest, int userSeq) {
        var notificationListQuery =
                notificationRequestConverter.toNotificationListQuery(request, pagingRequest, userSeq);
        var notifications = notificationFindService.findAll(notificationListQuery);
        var response = notificationResponseConverter.toNotificationListResponse(notifications);
        var page =
                CursorApiPage.of(notifications, pagingRequest.ps(), null, NotificationData::getNotificationSeq, null);
        return CursorPaginationResponse.of(response, page);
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
