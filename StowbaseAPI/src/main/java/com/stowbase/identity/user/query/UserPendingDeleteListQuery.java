package com.stowbase.identity.user.query;

import com.stowbase.common.page.query.CursorPaginationQuery;
import java.time.Instant;
import lombok.Builder;
import lombok.Getter;

@Builder
@Getter
public class UserPendingDeleteListQuery {
    private Instant pendingDeleteStartDate;
    private Instant pendingDeleteEndDate;
    private Instant deleteScheduleStartDate;
    private Instant deleteScheduleEndDate;
    private Integer tenantSeq;
    private CursorPaginationQuery page;
}
