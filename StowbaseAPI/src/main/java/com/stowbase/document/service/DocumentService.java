package com.stowbase.document.service;

import com.stowbase.document.dto.DocumentCreateDto;
import com.stowbase.document.dto.DocumentCreateResult;

public interface DocumentService {
    
    DocumentCreateResult create(DocumentCreateDto dto);
    
}
