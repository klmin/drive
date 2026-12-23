package com.stowbase.api.v1.share.response;

import com.stowbase.global.annotation.StowbaseDateTimeFormat;
import com.stowbase.resource.enums.ResourceType;
import com.stowbase.user.enums.UserStatus;

import java.time.Instant;

public record SharedListResponse
(
        Long shareTargetSeq,
        Integer userSeq,
        Long shareSeq,
        Long resourceSeq,
        ResourceType resourceType,
        Long parentFolderSeq,
        String parentFolderName,
        String resourceName,
        String ext,
        Integer sharedByUserSeq,
        Integer ownerSeq,
        String ownerId,
        String ownerName,
        UserStatus ownerStatus,
        Integer ownerTenantSeq,
        String ownerTenantName,
        String fullPathSeq,
        String fullPath,
        Long sizeByte,
        Boolean isLocked,
        Boolean isStarred,
        Long starredSeq,
        @StowbaseDateTimeFormat
        Instant shareDate,
        Boolean canView,
        Boolean canEdit,
        Boolean canDownload,
        Boolean canUpload,
        Boolean canDelete,
        Boolean canShare,
        String shareTargetRegisterUserId,
        String shareTargetRegisterUserName,
        UserStatus shareTargetRegisterUserStatus,
        @StowbaseDateTimeFormat
        Instant shareTargetRegisterDate,
        String shareTargetUpdateUserId,
        String shareTargetUpdateUserName,
        UserStatus shareTargetUpdateUserStatus,
        @StowbaseDateTimeFormat
        Instant shareTargetUpdateDate,
        String resourceRegisterUserId,
        String resourceRegisterUserName,
        UserStatus resourceRegisterUserStatus,
        @StowbaseDateTimeFormat
        Instant resourceRegisterDate,
        String resourceUpdateUserId,
        String resourceUpdateUserName,
        UserStatus resourceUpdateUserStatus,
        @StowbaseDateTimeFormat
        Instant resourceUpdateDate,
        @StowbaseDateTimeFormat
        Instant recentUpdateDate
)
{
}
