package com.stowbase.drive.adapter.in.web.recent.response;

import com.stowbase.common.annotation.StowbaseDateTimeFormat;
import com.stowbase.drive.resource.enums.ResourceLocation;
import com.stowbase.drive.resource.enums.ResourceType;
import com.stowbase.identity.user.enums.UserStatus;
import java.time.Instant;

public record RecentListResponse(
        Long recentSeq,
        Integer userSeq,
        Long resourceSeq,
        Integer sharedByUserSeq,
        String ownerId,
        String ownerName,
        Integer ownerSeq,
        UserStatus ownerStatus,
        Integer ownerTenantSeq,
        String ownerTenantName,
        ResourceType resourceType,
        Long parentFolderSeq,
        String parentFolderName,
        String resourceName,
        String ext,
        String fullPathSeq,
        String fullPath,
        Long sizeByte,
        Boolean isLocked,
        Boolean isStarred,
        Long starredSeq,
        Boolean isShared,
        Long shareSeq,
        Long shareResourceSeq,
        Long shareTargetSeq,
        Boolean canView,
        Boolean canEdit,
        Boolean canDownload,
        Boolean canUpload,
        Boolean canDelete,
        Boolean canShare,
        String resourceRegisterUserId,
        String resourceRegisterUserName,
        UserStatus resourceRegisterUserStatus,
        @StowbaseDateTimeFormat Instant resourceRegisterDate,
        String resourceUpdateUserId,
        String resourceUpdateUserName,
        UserStatus resourceUpdateUserStatus,
        @StowbaseDateTimeFormat Instant resourceUpdateDate,
        @StowbaseDateTimeFormat Instant recentRegisterDate,
        @StowbaseDateTimeFormat Instant recentUpdateDate,
        ResourceLocation resourceLocation) {}
