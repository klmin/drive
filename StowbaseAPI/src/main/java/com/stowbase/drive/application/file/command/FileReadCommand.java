package com.stowbase.drive.application.file.command;

public record FileReadCommand(Long resourceSeq, Integer sharedByUserSeq, Integer offset) {}
