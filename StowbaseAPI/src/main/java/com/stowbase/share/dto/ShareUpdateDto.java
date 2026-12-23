package com.stowbase.share.dto;

import com.stowbase.permission.support.PermissionHolder;
import com.stowbase.resource.enums.ResourceType;
import com.stowbase.share.enums.ShareType;
import com.stowbase.share.target.dto.ShareTargetsReplaceDto;
import lombok.Builder;
import lombok.Getter;

@Builder
@Getter
public class ShareUpdateDto implements PermissionHolder {
    
    private Long shareSeq;
    private Integer userSeq;
    private Integer ownerTenantSeq;
    private ShareType shareType;
    private Boolean canView;
    private Boolean canEdit;
    private Boolean canDownload;
    private Boolean canUpload;
    private Boolean canDelete;
    private Boolean canShare;
    private ShareType previousShareType;
    private ResourceType resourceType;
    private Long resourceSeq;
    private String resourceName;
    private ShareTargetsReplaceDto targetsReplaceDto;
}
