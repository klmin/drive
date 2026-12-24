package com.stowbase.drive.adapter.in.web.document.converter;

import com.stowbase.drive.adapter.in.web.document.response.DocumentCreateResponse;
import com.stowbase.drive.application.document.info.DocumentCreateInfo;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface DocumentResponseConverter {

    @Mapping(target = "userSeq", source = "ownerUserSeq")
    DocumentCreateResponse toCreateResponse(DocumentCreateInfo info);
}
