package com.stowbase.notification.service;

import com.stowbase.notification.dto.NotificationAllReadDto;
import com.stowbase.notification.dto.NotificationReadDto;
import com.stowbase.notification.dto.NotificationWithEventSaveDto;
import com.stowbase.notification.result.NotificationUnreadResult;

import java.util.List;

public interface NotificationService {
    
    void saveNotificationWithEvent(NotificationWithEventSaveDto dto);
    void saveNotificationWithEventBatch(List<NotificationWithEventSaveDto> list);
    void markAllAsRead(NotificationAllReadDto dto);
    NotificationUnreadResult applyReadStateAndCountUnread(NotificationReadDto dto);
    NotificationUnreadResult countUnread(int userSeq);
    void deleteByUsers(List<Integer> userSeqList);
}
