package com.stowbase.notification.cleanup;

import com.stowbase.identity.user.cleanup.UserDataCleaner;
import com.stowbase.notification.service.NotificationService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class NotificationUserDataCleaner implements UserDataCleaner {

    private final NotificationService notificationService;

    @Override
    public void deleteByUsers(List<Integer> userSeqList) {
        notificationService.deleteByUsers(userSeqList);
    }
}
