package com.stowbase.drive.document.converter;

import com.stowbase.drive.document.dto.DocumentCreateDto;
import com.stowbase.drive.resource.dto.file.FileUploadDto;
import com.stowbase.drive.resource.enums.ResourceSaveType;
import com.stowbase.drive.resource.util.ResourceUtil;
import com.stowbase.drive.resource.util.file.FileExtractResult;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(
        componentModel = "spring",
        imports = {ResourceSaveType.class})
public interface DocumentToResourceConverter {

    @Mapping(target = "contentType", source = "contentType")
    @Mapping(target = "fileSize", source = "fileSize")
    @Mapping(target = "resourceSaveType", expression = "java(ResourceSaveType.DUPLICATE)")
    FileUploadDto toFileUploadDto(
            DocumentCreateDto dto, FileExtractResult extracted, String contentType, long fileSize);

    default FileUploadDto toFileUploadDto(DocumentCreateDto dto, String fileName, String contentType, long fileSize) {
        FileExtractResult extracted = ResourceUtil.extract(fileName);
        return toFileUploadDto(dto, extracted, contentType, fileSize);
    }
}
