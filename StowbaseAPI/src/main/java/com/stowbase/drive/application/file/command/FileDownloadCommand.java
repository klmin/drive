package com.stowbase.drive.application.file.command;

public record FileDownloadCommand(Long resourceSeq, Integer sharedByUserSeq) {}
