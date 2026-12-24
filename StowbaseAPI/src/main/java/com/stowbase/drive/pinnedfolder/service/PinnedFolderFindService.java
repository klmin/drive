package com.stowbase.drive.pinnedfolder.service;

import com.stowbase.common.valid.StowbaseAssert;
import com.stowbase.drive.pinnedfolder.data.PinnedFolderData;
import com.stowbase.drive.pinnedfolder.exception.PinnedFolderErrorCode;
import com.stowbase.drive.pinnedfolder.query.PinnedFolderExistsQuery;
import com.stowbase.drive.pinnedfolder.query.PinnedFolderListQuery;
import com.stowbase.drive.pinnedfolder.repository.PinnedFolderQueryRepository;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class PinnedFolderFindService {

    private final PinnedFolderQueryRepository pinnedFolderQueryRepository;

    public void existsPinnedFolder(PinnedFolderExistsQuery query) {
        var result = pinnedFolderQueryRepository.existsPinnedFolder(query);
        StowbaseAssert.throwIfTrue(result, PinnedFolderErrorCode.CONFLICT);
    }

    public List<PinnedFolderData> findPinnedFolders(PinnedFolderListQuery query) {
        return pinnedFolderQueryRepository.findPinnedFolders(query);
    }
}
