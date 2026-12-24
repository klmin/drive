package com.stowbase.identity.user.query;

import java.time.Instant;
import java.util.List;
import lombok.Builder;
import lombok.Getter;

@Builder
@Getter
public class UserDeleteMarkQuery {
    private List<Integer> userSeqList;
    private Instant deleteDate;
    private Integer updateUserSeq;
    private Instant updateDate;
    private boolean requirePendingDelete;
}
