package com.stowbase.drive.postprocess.orchestrator.dto;

import com.stowbase.drive.postprocess.enums.MoveContextType;
import com.stowbase.drive.resource.enums.ResourceType;
import com.stowbase.drive.share.enums.ShareCleanupAction;
import java.time.Instant;
import java.util.List;

public record PostProcessMoveDto(
        Integer userSeq,
        Integer targetUserSeq,
        Integer actorUserSeq,
        String userName,
        String fileName,
        List<Long> resourceSeqList,
        Instant occurredDatetime,
        Long totalSizeByte,
        MoveContextType moveContextType,
        ShareCleanupAction shareCleanupAction,
        ResourceType resourceType,
        Integer tenantSeq) {}
