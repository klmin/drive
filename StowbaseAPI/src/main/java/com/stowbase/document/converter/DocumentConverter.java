package com.stowbase.document.converter;

import com.stowbase.document.dto.DocumentCreateResult;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface DocumentConverter {
    DocumentCreateResult toCreateResult(Long resourceSeq, Integer userSeq);
}
