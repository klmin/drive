package com.stowbase.drive.share.dto;

import com.stowbase.drive.permission.support.PermissionHolder;
import com.stowbase.drive.resource.enums.ResourceType;
import com.stowbase.drive.share.enums.ShareType;
import com.stowbase.drive.share.target.dto.ShareTargetSaveDto;
import java.time.Instant;
import java.util.List;
import lombok.Builder;
import lombok.Getter;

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
