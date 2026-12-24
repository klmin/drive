package com.stowbase.drive.resource.query;

import lombok.Builder;
import lombok.Getter;

@Builder
@Getter
public class ResourceDeleteQuery {

    private Long resourceSeq;
    private Integer userSeq;
}
