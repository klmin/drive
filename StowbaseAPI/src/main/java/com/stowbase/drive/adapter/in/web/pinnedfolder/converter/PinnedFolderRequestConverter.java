package com.stowbase.drive.adapter.in.web.pinnedfolder.converter;

import com.stowbase.drive.adapter.in.web.pinnedfolder.request.PinnedFolderSaveRequest;
import com.stowbase.drive.pinnedfolder.dto.PinnedFolderSaveDto;
import com.stowbase.drive.pinnedfolder.query.PinnedFolderDeleteQuery;
import com.stowbase.drive.pinnedfolder.query.PinnedFolderListQuery;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface PinnedFolderRequestConverter {

    PinnedFolderListQuery toPinnedFolderListQuery(Integer userSeq);

    @Mapping(target = "resourceSeq", source = "request.rs")
    @Mapping(target = "sharedByUserSeq", source = "sharedByUserSeq")
    PinnedFolderSaveDto toPinnedFolderSaveDto(PinnedFolderSaveRequest request, int userSeq, int sharedByUserSeq);

    PinnedFolderDeleteQuery toPinnedFolderDeleteQuery(Integer userSeq, Long pinnedFolderSeq);
}
