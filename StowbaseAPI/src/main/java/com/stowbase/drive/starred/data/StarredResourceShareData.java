package com.stowbase.drive.starred.data;

import com.stowbase.drive.resource.enums.ResourceLocation;
import com.stowbase.drive.resource.enums.ResourceType;
import com.stowbase.drive.resource.support.SortFieldHolder;
import com.stowbase.identity.user.enums.UserStatus;
import java.time.Instant;
import lombok.Builder;
import lombok.Getter;

@Builder
@Getter
public class StarredResourceShareData implements SortFieldHolder {
    private Long starredSeq;
    private Integer userSeq;
    private Long resourceSeq;
    private Integer sharedByUserSeq;
    private Integer ownerSeq;
    private String ownerId;
    private String ownerName;
    private UserStatus ownerStatus;
    private Integer ownerTenantSeq;
    private String ownerTenantName;
    private ResourceType resourceType;
    private Long parentFolderSeq;
    private String parentFolderName;
    private String resourceName;
    private String ext;
    private String fullPathSeq;
    private String fullPath;
    private Long sizeByte;
    private Boolean isLocked;
    private Boolean isShared;
    private Long shareSeq;
    private Long shareResourceSeq;
    private Long shareTargetSeq;
    private Boolean canView;
    private Boolean canEdit;
    private Boolean canDownload;
    private Boolean canUpload;
    private Boolean canDelete;
    private Boolean canShare;
    private String resourceRegisterUserId;
    private String resourceRegisterUserName;
    private UserStatus resourceRegisterUserStatus;
    private Instant resourceRegisterDate;
    private String resourceUpdateUserId;
    private String resourceUpdateUserName;
    private UserStatus resourceUpdateUserStatus;
    private Instant resourceUpdateDate;
    private Instant starredRegisterDate;
    private ResourceLocation resourceLocation;

    @Override
    public Instant getUpdateDate() {
        return this.resourceUpdateDate;
    }

    @Override
    public Instant getRecentUpdateDate() {
        return this.resourceUpdateDate;
    }

    @Override
    public Instant getRegisterDate() {
        return this.resourceRegisterDate;
    }

    @Override
    public Instant getShareDate() {
        return null;
    }
}
