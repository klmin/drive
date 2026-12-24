package com.stowbase.drive.share.query;

import java.util.List;
import lombok.Builder;
import lombok.Getter;

@Builder
@Getter
public class ShareDeleteResourcesQuery {
    private Integer userSeq;
    private List<Long> resourceSeqList;
}
