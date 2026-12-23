package com.stowbase.application.resource.command;

public record ResourceMoveCommand
(
    Integer sharedByUserSeq,
    Integer targetUserSeq,
    Long parentFolderSeq
)
{
}
