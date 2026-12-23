package com.stowbase.api.v1.document.converter;

import com.stowbase.api.v1.document.response.DocumentCreateResponse;
import com.stowbase.application.document.info.DocumentCreateInfo;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface DocumentResponseConverter {

    @Mapping(target = "userSeq", source = "ownerUserSeq")
    DocumentCreateResponse toCreateResponse(DocumentCreateInfo info);

}
