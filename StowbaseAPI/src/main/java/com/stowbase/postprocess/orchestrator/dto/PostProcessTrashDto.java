package com.stowbase.postprocess.orchestrator.dto;

import com.stowbase.resource.contract.ResourceBrief;
import com.stowbase.resource.enums.ResourceType;
import java.time.Instant;
import java.util.List;

public record PostProcessTrashDto(
        Integer userSeq,
        String userName,
        List<ResourceBrief> resourceBriefs,
        ResourceType resourceType,
        Integer actorUserSeq,
        Instant occurredDatetime,
        Integer tenantSeq) {}
