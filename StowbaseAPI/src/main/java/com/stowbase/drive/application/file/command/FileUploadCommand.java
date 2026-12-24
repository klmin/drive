package com.stowbase.drive.application.file.command;

import com.stowbase.drive.resource.enums.ResourceSaveType;
import org.springframework.web.multipart.MultipartFile;

public record FileUploadCommand(
        Integer sharedByUserSeq,
        Long parentFolderSeq,
        Long resourceSeq,
        MultipartFile file,
        ResourceSaveType saveType) {}
