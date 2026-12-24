package com.stowbase.drive.adapter.in.web.file.converter;

import com.stowbase.drive.adapter.in.web.file.request.FileCopyRequest;
import com.stowbase.drive.adapter.in.web.file.request.FileDownloadRequest;
import com.stowbase.drive.adapter.in.web.file.request.FileMoveRequest;
import com.stowbase.drive.adapter.in.web.file.request.FileRenameRequest;
import com.stowbase.drive.adapter.in.web.file.request.FileUploadRequest;
import com.stowbase.drive.adapter.in.web.file.request.FileViewRequest;
import com.stowbase.drive.application.file.command.FileCopyCommand;
import com.stowbase.drive.application.file.command.FileDownloadCommand;
import com.stowbase.drive.application.file.command.FileUploadCommand;
import com.stowbase.drive.application.resource.command.ResourceMoveCommand;
import com.stowbase.drive.application.resource.command.ResourceRenameCommand;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/**
 * 웹 Request → application Command 변환 전담. 도메인 방향 매핑은 application의 FileCommandConverter로 이관됨.
 */
@Mapper(componentModel = "spring")
public interface FileRequestConverter {

    @Mapping(target = "sharedByUserSeq", source = "ss")
    @Mapping(target = "parentFolderSeq", source = "pfs")
    @Mapping(target = "resourceSeq", source = "rs")
    @Mapping(target = "saveType", source = "st")
    FileUploadCommand toUploadCommand(FileUploadRequest request);

    @Mapping(target = "sharedByUserSeq", source = "ss")
    @Mapping(target = "newResourceName", source = "rn")
    @Mapping(target = "nameConflictPolicy", source = "ncp")
    ResourceRenameCommand toRenameCommand(FileRenameRequest request);

    @Mapping(target = "sharedByUserSeq", source = "ss")
    @Mapping(target = "targetUserSeq", source = "ts")
    @Mapping(target = "parentFolderSeq", source = "pfs")
    ResourceMoveCommand toMoveCommand(FileMoveRequest request);

    @Mapping(target = "sharedByUserSeq", source = "ss")
    @Mapping(target = "targetUserSeq", source = "ts")
    @Mapping(target = "parentFolderSeq", source = "pfs")
    FileCopyCommand toCopyCommand(FileCopyRequest request);

    @Mapping(target = "sharedByUserSeq", source = "ss")
    FileDownloadCommand toDownloadCommand(FileDownloadRequest request);

    @Mapping(target = "sharedByUserSeq", source = "ss")
    FileDownloadCommand toDownloadCommand(FileViewRequest request);
}
