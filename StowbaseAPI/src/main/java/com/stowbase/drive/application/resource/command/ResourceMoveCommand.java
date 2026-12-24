package com.stowbase.drive.application.resource.command;

public record ResourceMoveCommand(Integer sharedByUserSeq, Integer targetUserSeq, Long parentFolderSeq) {}
