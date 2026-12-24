package com.stowbase.drive.cleanup;

import com.stowbase.drive.pinnedfolder.service.PinnedFolderService;
import com.stowbase.drive.quota.alert.state.service.UserQuotaAlertStateService;
import com.stowbase.drive.recent.service.RecentService;
import com.stowbase.drive.resource.data.ResourceStorageKeyData;
import com.stowbase.drive.resource.event.ResourceDeletedEvent;
import com.stowbase.drive.resource.service.ResourceFindService;
import com.stowbase.drive.resource.service.ResourceService;
import com.stowbase.drive.share.service.ShareService;
import com.stowbase.drive.starred.service.StarredService;
import com.stowbase.drive.trash.service.TrashService;
import com.stowbase.identity.user.cleanup.UserDataCleaner;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class DriveUserDataCleaner implements UserDataCleaner {

    private final PinnedFolderService pinnedFolderService;
    private final RecentService recentService;
    private final StarredService starredService;
    private final TrashService trashService;
    private final UserQuotaAlertStateService userQuotaAlertStateService;
    private final ShareService shareService;
    private final ResourceFindService resourceFindService;
    private final ResourceService resourceService;
    private final ApplicationEventPublisher publisher;

    @Override
    public void deleteByUsers(List<Integer> userSeqList) {
        // 행을 지우기 전에 모은다. 실제 스토리지 삭제는 커밋 뒤
        var storageKeys = resourceFindService.findStorageKeysByUserSeqList(userSeqList).stream()
                .map(ResourceStorageKeyData::getResourceSaveName)
                .toList();

        pinnedFolderService.unpinFoldersByUsers(userSeqList);
        recentService.deleteByUsers(userSeqList);
        starredService.deleteByUsers(userSeqList);
        trashService.deleteByUserSeqList(userSeqList);
        userQuotaAlertStateService.deleteByUserSeqList(userSeqList);
        shareService.deleteByUsers(userSeqList);
        resourceService.deleteByUsers(userSeqList);

        publisher.publishEvent(new ResourceDeletedEvent(storageKeys));
    }
}
