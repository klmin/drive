package com.stowbase.notification.service.impl;

import com.stowbase.notification.data.NotificationData;
import com.stowbase.notification.data.NotificationReadStateData;
import com.stowbase.notification.query.NotificationListQuery;
import com.stowbase.notification.query.NotificationReadStateFindQuery;
import com.stowbase.notification.repository.NotificationQueryRepository;
import com.stowbase.notification.service.NotificationFindService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DefaultNotificationFindService implements NotificationFindService {
    
    private final NotificationQueryRepository notificationQueryRepository;
    
    @Override
    public List<NotificationData> findAll(NotificationListQuery query) {
        return notificationQueryRepository.findAll(query);
    }
    
    @Override
    public NotificationReadStateData findReadStateData(NotificationReadStateFindQuery query) {
        return notificationQueryRepository.findReadStateData(query);
    }
    
}
