package com.stowbase.drive.resource.version.query;

import java.util.List;
import lombok.Builder;
import lombok.Getter;

@Builder
@Getter
public class ResourceVersionDeleteSeqListQuery {

    private List<Long> resourceSeqList;
    private Integer userSeq;
}
