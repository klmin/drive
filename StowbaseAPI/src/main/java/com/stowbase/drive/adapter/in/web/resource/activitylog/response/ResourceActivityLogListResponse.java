package com.stowbase.drive.adapter.in.web.resource.activitylog.response;

import com.stowbase.common.annotation.StowbaseDateTimeFormat;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@NoArgsConstructor
public class ResourceActivityLogListResponse {

    private Long activityLogSeq;
    private String actionType;
    private Integer registerUserSeq;
    private Long registerResourceSeq;

    @StowbaseDateTimeFormat
    private String registerDate;

    private Object description; // 임시로 Object 사용
}
