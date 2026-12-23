package com.stowbase.application.recent.command;

public record RecentSaveCommand
(
    Long resourceSeq,
    Integer sharedByUserSeq
)
{
}
