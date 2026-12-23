package com.stowbase.application.file.command;

public record FileReadCommand
(
    Long resourceSeq,
    Integer sharedByUserSeq,
    Integer offset
)
{
}
