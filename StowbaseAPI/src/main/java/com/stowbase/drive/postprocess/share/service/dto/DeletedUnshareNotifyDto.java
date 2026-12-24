package com.stowbase.drive.postprocess.share.service.dto;

import com.stowbase.drive.resource.contract.ResourceBrief;
import com.stowbase.drive.resource.enums.ResourceType;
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
