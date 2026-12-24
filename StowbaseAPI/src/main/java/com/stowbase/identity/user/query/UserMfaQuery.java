package com.stowbase.identity.user.query;

import java.time.Instant;
import lombok.Builder;
import lombok.Getter;

@Builder
@Getter
public class UserMfaQuery {
    private Integer userSeq;
    private Integer tenantSeq;
    private String mfaSecretKey;
    private Instant mfaSetupDate;
    private Instant mfaConfirmDate;
    private Instant cutoffAt;
    private Integer updateUserSeq;
    private Instant updateDate;
}
