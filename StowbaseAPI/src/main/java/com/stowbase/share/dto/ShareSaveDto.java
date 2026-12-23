package com.stowbase.share.dto;

import com.stowbase.permission.support.PermissionHolder;
import com.stowbase.resource.enums.ResourceType;
import com.stowbase.share.enums.ShareType;
import com.stowbase.share.target.dto.ShareTargetSaveDto;
import lombok.Builder;
import lombok.Getter;

import java.time.Instant;
import java.util.List;

@Builder
@Getter
public class ShareSaveDto implements PermissionHolder {
    private Integer userSeq;
    private Long resourceSeq;
    private ResourceType resourceType;
    private ShareType shareType;
    private Boolean canView;
    private Boolean canEdit;
    private Boolean canDownload;
    private Boolean canUpload;
    private Boolean canDelete;
    private Boolean canShare;
    private String password;
    private Boolean isPasswordEnabled;
    private Instant expireDate;
    private List<ShareTargetSaveDto> targets;
    
}
