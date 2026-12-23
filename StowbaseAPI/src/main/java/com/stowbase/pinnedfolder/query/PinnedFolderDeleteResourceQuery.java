package com.stowbase.pinnedfolder.query;

public record PinnedFolderDeleteResourceQuery
(
    Integer userSeq,
    int sharedByUserSeq,
    long resourceSeq
)
{
}
