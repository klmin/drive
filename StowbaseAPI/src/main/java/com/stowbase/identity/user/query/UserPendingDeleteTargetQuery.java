package com.stowbase.identity.user.query;

import java.time.Instant;
import java.util.List;
import lombok.Builder;
import lombok.Getter;

@Builder
@Getter
public class UserPendingDeleteTargetQuery {
    private List<Integer> userSeqList;
    private Instant deleteDueAt;
}
