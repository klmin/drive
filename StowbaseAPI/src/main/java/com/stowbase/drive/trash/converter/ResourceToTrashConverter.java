package com.stowbase.drive.trash.converter;

import com.stowbase.drive.resource.data.ResourceDetailData;
import com.stowbase.drive.trash.dto.TrashSaveDto;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface ResourceToTrashConverter {

    TrashSaveDto toSaveDto(ResourceDetailData resource);
}
