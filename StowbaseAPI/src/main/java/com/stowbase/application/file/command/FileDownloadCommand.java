package com.stowbase.application.file.command;

public record FileDownloadCommand
(
    Long resourceSeq,
    Integer sharedByUserSeq
)
{
}
