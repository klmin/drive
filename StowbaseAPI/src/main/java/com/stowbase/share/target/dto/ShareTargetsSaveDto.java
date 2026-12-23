package com.stowbase.share.target.dto;

import com.stowbase.resource.enums.ResourceType;
import com.stowbase.share.enums.ShareType;
import lombok.Builder;
import lombok.Getter;

import java.util.List;

@Builder
@Getter
public class ShareTargetsSaveDto {
    private ShareType shareType;
    private ResourceType resourceType;
    private List<ShareTargetSaveDto> targets;
}
