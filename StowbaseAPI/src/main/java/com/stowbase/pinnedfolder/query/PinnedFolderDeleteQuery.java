package com.stowbase.pinnedfolder.query;

import lombok.Builder;
import lombok.Getter;

@Builder
@Getter
public class PinnedFolderDeleteQuery {
    private Integer userSeq;
    private Long pinnedFolderSeq;
}
