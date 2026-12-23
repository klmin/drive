package com.stowbase.share.target.dto;

import com.stowbase.resource.enums.ResourceType;
import com.stowbase.share.enums.ShareType;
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
