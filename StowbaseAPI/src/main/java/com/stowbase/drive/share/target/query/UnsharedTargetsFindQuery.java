package com.stowbase.drive.share.target.query;

import java.util.List;
import lombok.Builder;
import lombok.Getter;

@Builder
@Getter
public class UnsharedTargetsFindQuery {
    private List<Integer> targetUserSeqList;
    private Integer userSeq;
    private Long shareSeq;
    private Boolean isDelete;
}
