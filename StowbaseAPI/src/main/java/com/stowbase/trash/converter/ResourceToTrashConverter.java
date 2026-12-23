package com.stowbase.trash.converter;

import com.stowbase.resource.data.ResourceDetailData;
import com.stowbase.trash.dto.TrashSaveDto;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface ResourceToTrashConverter {
    
    TrashSaveDto toSaveDto(ResourceDetailData resource);
}
