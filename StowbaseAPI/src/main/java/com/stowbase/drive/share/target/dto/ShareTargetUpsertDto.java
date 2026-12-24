package com.stowbase.drive.share.target.dto;

import com.stowbase.drive.permission.support.PermissionHolder;
import java.time.Instant;
import lombok.Builder;
import lombok.Getter;

@Builder
@Getter
public class ShareTargetUpsertDto implements PermissionHolder {
    private Integer userSeq;
    private Long shareSeq;
    private Long resourceSeq;
    private Integer sharedByUserSeq;
    private Instant shareDate;
    private Boolean canView;
    private Boolean canEdit;
    private Boolean canDownload;
    private Boolean canUpload;
    private Boolean canDelete;
    private Boolean canShare;
}
