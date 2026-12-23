package com.stowbase.share.target.dto;

import com.stowbase.permission.support.PermissionHolder;
import java.time.Instant;
import lombok.Builder;
import lombok.Getter;
import lombok.Setter;

@Builder
@Getter
public class ShareTargetSaveDto implements PermissionHolder {
    private Integer userSeq;

    @Setter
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
