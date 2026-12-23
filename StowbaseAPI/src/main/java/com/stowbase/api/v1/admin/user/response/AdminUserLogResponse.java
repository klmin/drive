package com.stowbase.api.v1.admin.user.response;

import com.stowbase.global.annotation.StowbaseDateTimeFormat;

import java.time.Instant;

public record AdminUserLogResponse(
        Long userLogSeq,
        Integer userSeq,
        String region,
        String ipAddress,
        String activityType,
        String actorType,
        @StowbaseDateTimeFormat
        Instant registerDate
) {
}
