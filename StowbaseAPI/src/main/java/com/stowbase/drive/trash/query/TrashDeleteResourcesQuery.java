package com.stowbase.drive.trash.query;

import java.util.List;
import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class TrashDeleteResourcesQuery {

    private Integer userSeq;

    private List<Long> resourceSeqList;
}
