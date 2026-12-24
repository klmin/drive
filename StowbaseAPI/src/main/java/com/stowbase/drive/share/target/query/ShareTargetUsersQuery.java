package com.stowbase.drive.share.target.query;

import java.util.List;
import lombok.Builder;
import lombok.Getter;

@Builder
@Getter
public class ShareTargetUsersQuery {
    private Integer sharedByUserSeq;
    private Integer targetUserSeq;
    private List<Long> shareSeqList;
    private Long resourceSeq;
    private Boolean isDelete;
}
