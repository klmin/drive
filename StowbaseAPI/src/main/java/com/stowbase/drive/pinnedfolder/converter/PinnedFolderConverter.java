package com.stowbase.drive.pinnedfolder.converter;

import com.stowbase.drive.pinnedfolder.dto.PinnedFolderSaveDto;
import com.stowbase.drive.pinnedfolder.entity.PinnedFolder;
import com.stowbase.drive.pinnedfolder.query.PinnedFolderCountQuery;
import com.stowbase.drive.pinnedfolder.query.PinnedFolderExistsQuery;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface PinnedFolderConverter {

    PinnedFolderCountQuery toPinnedFolderCountQuery(Integer userSeq);

    PinnedFolderExistsQuery toPinnedFolderExistsQuery(Integer userSeq, Long resourceSeq, Integer sharedByUserSeq);

    PinnedFolder toSavePinnedFolder(PinnedFolderSaveDto dto);
}
