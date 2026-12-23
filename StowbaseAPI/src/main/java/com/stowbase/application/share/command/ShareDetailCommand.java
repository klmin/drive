package com.stowbase.application.share.command;

public record ShareDetailCommand
(
    Long shareSeq,
    Integer sharedByUserSeq
)
{
}
