package com.stowbase.identity.adapter.in.web.admin.user.response;

import com.stowbase.common.annotation.StowbaseDateTimeFormat;
import java.time.Instant;

public record AdminUserLogResponse(
        Long userLogSeq,
        Integer userSeq,
        String region,
        String ipAddress,
        String activityType,
        String actorType,
        @StowbaseDateTimeFormat Instant registerDate) {}
