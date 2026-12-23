package com.stowbase.notification.event.repository;

import com.stowbase.notification.event.entity.NotificationEvent;
import java.util.List;

public interface NotificationEventRepository {
    NotificationEvent save(NotificationEvent entity);

    int deleteBySharedByUserSeqList(List<Integer> sharedByUserSeqList);
}
