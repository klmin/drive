package com.stowbase.drive.share.target.query;

import java.util.List;
import lombok.Builder;
import lombok.Getter;

@Builder
@Getter
public class ShareTargetResourceUsersQuery {
    private Integer sharedByUserSeq;
    private Integer targetUserSeq;
    private List<Long> resourceSeqList;
    private Boolean isDelete;
}
