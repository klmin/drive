package com.stowbase.drive.adapter.in.web.document.converter;

import com.stowbase.drive.adapter.in.web.document.request.DocumentCreateRequest;
import com.stowbase.drive.application.document.command.DocumentCreateCommand;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface DocumentRequestConverter {

    @Mapping(target = "targetUserSeq", source = "ss")
    @Mapping(target = "parentFolderSeq", source = "pfs")
    @Mapping(target = "templateType", source = "tt")
    DocumentCreateCommand toCreateCommand(DocumentCreateRequest request);
}
