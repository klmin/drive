package com.stowbase.pinnedfolder.service;

import com.stowbase.pinnedfolder.data.PinnedFolderData;
import com.stowbase.pinnedfolder.exception.PinnedFolderErrorCode;
import com.stowbase.pinnedfolder.query.PinnedFolderExistsQuery;
import com.stowbase.pinnedfolder.query.PinnedFolderListQuery;
import com.stowbase.pinnedfolder.repository.PinnedFolderQueryRepository;
import com.stowbase.valid.StowbaseAssert;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class PinnedFolderFindService {
    
    private final PinnedFolderQueryRepository pinnedFolderQueryRepository;
    
    public void existsPinnedFolder(PinnedFolderExistsQuery query){
        var result = pinnedFolderQueryRepository.existsPinnedFolder(query);
        StowbaseAssert.throwIfTrue(result, PinnedFolderErrorCode.CONFLICT);
    }
    
    public List<PinnedFolderData> findPinnedFolders(PinnedFolderListQuery query){
        return pinnedFolderQueryRepository.findPinnedFolders(query);
    }
    
}
