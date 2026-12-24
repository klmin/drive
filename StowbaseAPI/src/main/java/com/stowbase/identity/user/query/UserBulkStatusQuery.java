package com.stowbase.identity.user.query;

import java.util.List;
import lombok.Builder;
import lombok.Getter;

@Builder
@Getter
public class UserBulkStatusQuery {
    private List<String> userIds;
    private Integer tenantSeq;
}
