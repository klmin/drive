package com.stowbase.drive.document.service;

import com.stowbase.drive.document.dto.DocumentCreateDto;
import com.stowbase.drive.document.dto.DocumentCreateResult;

public interface DocumentService {

    DocumentCreateResult create(DocumentCreateDto dto);
}
