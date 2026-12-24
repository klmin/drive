package com.stowbase.drive.share.target.dto;

import com.stowbase.drive.resource.enums.ResourceType;
import com.stowbase.drive.share.enums.ShareType;
import java.util.List;
import lombok.Builder;
import lombok.Getter;

@Builder
@Getter
public class ShareTargetsReplaceDto {
    private Long shareSeq;
    private Integer sharedByUserSeq;
    private ShareType shareType;
    private ResourceType resourceType;
    private Long resourceSeq;
    private List<ShareTargetUpsertDto> targets;
}
