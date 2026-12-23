package com.stowbase.api.v1.pinnedfolder.converter;

import com.stowbase.api.v1.pinnedfolder.response.PinnedFolderListResponse;
import com.stowbase.pinnedfolder.data.PinnedFolderData;
import java.util.List;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface PinnedFolderResponseConverter {

    List<PinnedFolderListResponse> toPinnedFolderListResponse(List<PinnedFolderData> list);
}
