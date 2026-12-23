package com.stowbase.application.folder.command;

public record FolderDownloadCommand
(
    Long resourceSeq,
    Integer sharedByUserSeq
)
{
}
