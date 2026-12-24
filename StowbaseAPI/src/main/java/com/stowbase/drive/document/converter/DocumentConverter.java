package com.stowbase.drive.document.converter;

import com.stowbase.drive.document.dto.DocumentCreateResult;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface DocumentConverter {
    DocumentCreateResult toCreateResult(Long resourceSeq, Integer userSeq);
}
