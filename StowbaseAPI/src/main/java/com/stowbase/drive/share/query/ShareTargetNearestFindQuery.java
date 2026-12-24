package com.stowbase.drive.share.query;

import java.util.List;
import lombok.Builder;
import lombok.Getter;

@Builder
@Getter
public class ShareTargetNearestFindQuery {
    private Integer userSeq;
    private Long shareSeq;
    private List<Integer> targetUserSeqList;
    private Boolean isDelete;
}
