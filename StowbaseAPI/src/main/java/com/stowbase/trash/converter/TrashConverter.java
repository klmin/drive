package com.stowbase.trash.converter;

import com.stowbase.trash.dto.TrashSaveDto;
import com.stowbase.trash.entity.Trash;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface TrashConverter {
    
    Trash toSaveTrash(TrashSaveDto dto);
}
