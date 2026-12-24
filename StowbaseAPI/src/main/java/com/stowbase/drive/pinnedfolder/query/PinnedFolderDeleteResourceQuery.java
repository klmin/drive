package com.stowbase.drive.pinnedfolder.query;

public record PinnedFolderDeleteResourceQuery(Integer userSeq, int sharedByUserSeq, long resourceSeq) {}
