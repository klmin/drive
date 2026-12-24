package com.stowbase.drive.adapter.in.web.pinnedfolder.converter;

import com.stowbase.drive.adapter.in.web.pinnedfolder.response.PinnedFolderListResponse;
import com.stowbase.drive.pinnedfolder.data.PinnedFolderData;
import java.util.List;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface PinnedFolderResponseConverter {

    List<PinnedFolderListResponse> toPinnedFolderListResponse(List<PinnedFolderData> list);
}
