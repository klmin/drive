package com.stowbase.api.v1.pinnedfolder.converter;

import com.stowbase.api.v1.pinnedfolder.response.PinnedFolderListResponse;
import com.stowbase.pinnedfolder.data.PinnedFolderData;
import org.mapstruct.Mapper;

import java.util.List;

@Mapper(componentModel = "spring")
public interface PinnedFolderResponseConverter {
    
    List<PinnedFolderListResponse> toPinnedFolderListResponse(List<PinnedFolderData> list);
  
    
}
