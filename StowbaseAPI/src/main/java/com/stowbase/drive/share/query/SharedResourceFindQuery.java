package com.stowbase.drive.share.query;

import lombok.Getter;
import lombok.experimental.SuperBuilder;

@SuperBuilder
@Getter
public class SharedResourceFindQuery extends ShareDefaultFindQuery {
    private Long resourceSeq;
}
