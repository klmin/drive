package com.stowbase.drive.share.target.dto;

import com.stowbase.drive.resource.enums.ResourceType;
import com.stowbase.drive.share.enums.ShareType;
import java.util.List;
import lombok.Builder;
import lombok.Getter;

@Builder
@Getter
public class ShareTargetsSaveDto {
    private ShareType shareType;
    private ResourceType resourceType;
    private List<ShareTargetSaveDto> targets;
}
