package com.stowbase.drive.share.query;

import lombok.Getter;
import lombok.experimental.SuperBuilder;

@SuperBuilder
@Getter
public class ShareDefaultFindQuery {
    private Long shareSeq;
    private Integer userSeq;
    private Boolean isDelete;
}
