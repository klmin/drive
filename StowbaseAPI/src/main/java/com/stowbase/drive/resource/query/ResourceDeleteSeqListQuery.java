package com.stowbase.drive.resource.query;

import java.util.List;
import lombok.Builder;
import lombok.Getter;

@Builder
@Getter
public class ResourceDeleteSeqListQuery {

    private List<Long> resourceSeqList;
    private Integer userSeq;
}
