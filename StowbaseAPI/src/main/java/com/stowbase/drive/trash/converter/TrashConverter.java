package com.stowbase.drive.trash.converter;

import com.stowbase.drive.trash.dto.TrashSaveDto;
import com.stowbase.drive.trash.entity.Trash;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface TrashConverter {

    Trash toSaveTrash(TrashSaveDto dto);
}
