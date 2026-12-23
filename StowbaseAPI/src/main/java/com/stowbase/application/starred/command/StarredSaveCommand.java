package com.stowbase.application.starred.command;

import lombok.Builder;

@Builder
public record StarredSaveCommand
(
    Long resourceSeq,
    Integer sharedByUserSeq
)
{
}
