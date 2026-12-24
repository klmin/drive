package com.stowbase.notification.adapter.in.web.notification.controller;

import com.stowbase.common.annotation.ParameterDoc;
import com.stowbase.common.config.externalapi.ExternalApi;
import com.stowbase.common.page.request.CursorPagingRequest;
import com.stowbase.common.response.ApiResponse;
import com.stowbase.identity.security.CustomUserDetails;
import com.stowbase.notification.adapter.in.web.notification.request.NotificationListRequest;
import com.stowbase.notification.adapter.in.web.notification.response.NotificationListResponse;
import com.stowbase.notification.adapter.in.web.notification.response.NotificationReadResponse;
import com.stowbase.notification.adapter.in.web.notification.usecase.NotificationUseCase;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/notifications")
@Tag(name = "Notifications")
public class NotificationController {

    private final NotificationUseCase notificationUseCase;

    @ExternalApi
    @Operation(
            summary = "List notifications",
            description = "Returns a page of notifications for the signed-in user using the supplied filters.")
    @GetMapping
    public ResponseEntity<ApiResponse<List<NotificationListResponse>>> findAllPaginated(
            @ModelAttribute NotificationListRequest request,
            @ModelAttribute @Valid CursorPagingRequest pagingRequest,
            @AuthenticationPrincipal CustomUserDetails details) {

        var response = notificationUseCase.findAllCursorPaginated(request, pagingRequest, details.getUserSeq());
        return ApiResponse.successWithCursor(response.getList(), response.getPage());
    }

    @ExternalApi
    @Operation(
            summary = "Count unread notifications",
            description = "Returns the number of unread notifications for the signed-in user.")
    @GetMapping("/unread-count")
    public ResponseEntity<ApiResponse<NotificationReadResponse>> countUnread(
            @AuthenticationPrincipal CustomUserDetails userDetails) {
        var response = new NotificationReadResponse(notificationUseCase.countUnread(userDetails.getUserSeq()));
        return ApiResponse.success(response);
    }

    @ExternalApi
    @Operation(
            summary = "Mark all notifications as read",
            description = "Marks the signed-in user's unread notifications as read.")
    @PatchMapping("/read-all")
    public ResponseEntity<ApiResponse<Void>> markAllAsRead(@AuthenticationPrincipal CustomUserDetails userDetails) {
        notificationUseCase.markAllAsRead(userDetails.getUserSeq());
        return ApiResponse.success();
    }

    @ExternalApi
    @Operation(
            summary = "Mark a notification as read",
            description = "Marks the selected notification as read and returns the updated unread count.")
    @PatchMapping("/{notificationSeq}/read")
    public ResponseEntity<ApiResponse<NotificationReadResponse>> markAsReadAndGetUnreadCount(
            @ParameterDoc(
                            title = "Notification ID",
                            description = "Numeric notificationSeq returned by the notification list.")
                    @PathVariable
                    Long notificationSeq,
            @AuthenticationPrincipal CustomUserDetails userDetails) {
        var response = notificationUseCase.markAsReadAndGetUnreadCount(notificationSeq, userDetails.getUserSeq());
        return ApiResponse.success(response);
    }

    @ExternalApi
    @Operation(
            summary = "Mark a notification as unread",
            description = "Marks the selected notification as unread and returns the updated unread count.")
    @PatchMapping("/{notificationSeq}/unread")
    public ResponseEntity<ApiResponse<NotificationReadResponse>> markAsUnreadAndGetUnreadCount(
            @ParameterDoc(
                            title = "Notification ID",
                            description = "Numeric notificationSeq returned by the notification list.")
                    @PathVariable
                    Long notificationSeq,
            @AuthenticationPrincipal CustomUserDetails userDetails) {
        var response = notificationUseCase.markAsUnreadAndGetUnreadCount(notificationSeq, userDetails.getUserSeq());
        return ApiResponse.success(response);
    }
}
