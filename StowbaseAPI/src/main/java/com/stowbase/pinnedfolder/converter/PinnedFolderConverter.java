package com.stowbase.pinnedfolder.converter;

import com.stowbase.pinnedfolder.dto.PinnedFolderSaveDto;
import com.stowbase.pinnedfolder.entity.PinnedFolder;
import com.stowbase.pinnedfolder.query.PinnedFolderCountQuery;
import com.stowbase.pinnedfolder.query.PinnedFolderExistsQuery;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface PinnedFolderConverter {
    
    PinnedFolderCountQuery toPinnedFolderCountQuery(Integer userSeq);
    PinnedFolderExistsQuery toPinnedFolderExistsQuery(Integer userSeq, Long resourceSeq, Integer sharedByUserSeq);
    PinnedFolder toSavePinnedFolder(PinnedFolderSaveDto dto);
}
