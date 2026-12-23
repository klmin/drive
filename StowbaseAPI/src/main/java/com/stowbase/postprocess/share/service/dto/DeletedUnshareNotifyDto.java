package com.stowbase.postprocess.share.service.dto;

import com.stowbase.resource.contract.ResourceBrief;
import com.stowbase.resource.enums.ResourceType;
import java.time.Instant;
import java.util.List;
import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class DeletedUnshareNotifyDto {
    private Integer userSeq;
    private String userName;
    private List<ResourceBrief> resourceBriefs;
    private ResourceType resourceType;
    private Integer actorUserSeq;
    private Instant occurredDatetime;
    private Integer tenantSeq;
    private String tenantName;
}
