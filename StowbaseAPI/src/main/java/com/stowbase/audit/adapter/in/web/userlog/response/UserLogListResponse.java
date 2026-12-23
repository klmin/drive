package com.stowbase.audit.adapter.in.web.userlog.response;

import com.stowbase.audit.userlog.data.UserLogData;
import com.stowbase.common.annotation.StowbaseDateTimeFormat;
import java.time.Instant;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@NoArgsConstructor
@AllArgsConstructor
public class UserLogListResponse {

    private Long userLogSeq;
    private Integer userSeq;
    private String region;
    private String ipAddress;
    private String activityType;
    private String actorType;

    @StowbaseDateTimeFormat
    private Instant registerDate;

    public static UserLogListResponse from(UserLogData data) {
        return new UserLogListResponse(
                data.getUserLogSeq(),
                data.getUserSeq(),
                data.getRegion(),
                data.getIpAddress(),
                data.getActivityType(),
                data.getActorType(),
                data.getRegisterDate());
    }
}
