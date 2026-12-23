package com.stowbase.notification.service;

import com.stowbase.notification.data.NotificationData;
import com.stowbase.notification.data.NotificationReadStateData;
import com.stowbase.notification.query.NotificationListQuery;
import com.stowbase.notification.query.NotificationReadStateFindQuery;

import java.util.List;

public interface NotificationFindService {
    
    List<NotificationData> findAll(NotificationListQuery query);
    NotificationReadStateData findReadStateData(NotificationReadStateFindQuery query);
}
