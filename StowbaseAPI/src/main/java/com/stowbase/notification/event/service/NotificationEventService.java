package com.stowbase.notification.event.service;

import com.stowbase.notification.event.dto.NotificationEventSaveDto;

import java.util.List;

public interface NotificationEventService {
    Long save(NotificationEventSaveDto dto);
    void deleteBySharedByUserSeqList(List<Integer> sharedByUserSeqList);
}
