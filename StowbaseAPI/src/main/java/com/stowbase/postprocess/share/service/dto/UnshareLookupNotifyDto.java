package com.stowbase.postprocess.share.service.dto;

import com.stowbase.resource.enums.ResourceType;
import java.time.Instant;
import java.util.List;
import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class UnshareLookupNotifyDto {
    private Integer userSeq;
    private Integer targetUserSeq;
    private String userName;
    private String fileName;
    private List<Long> resourceSeqList;
    private Integer actorUserSeq;
    private Instant occurredDatetime;
    private ResourceType resourceType;
    private Integer tenantSeq;
    private String tenantName;
}
