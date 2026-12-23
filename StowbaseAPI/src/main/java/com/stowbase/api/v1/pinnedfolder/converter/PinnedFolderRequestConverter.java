package com.stowbase.api.v1.pinnedfolder.converter;

import com.stowbase.api.v1.pinnedfolder.request.PinnedFolderSaveRequest;
import com.stowbase.pinnedfolder.dto.PinnedFolderSaveDto;
import com.stowbase.pinnedfolder.query.PinnedFolderDeleteQuery;
import com.stowbase.pinnedfolder.query.PinnedFolderListQuery;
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
