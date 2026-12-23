package com.stowbase.notification.query;

import com.stowbase.common.page.query.CursorPaginationQuery;
import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class NotificationListQuery {
    private Integer userSeq;
    private Boolean isRead;
    private CursorPaginationQuery page;
}
