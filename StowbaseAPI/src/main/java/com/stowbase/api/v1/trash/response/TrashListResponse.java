package com.stowbase.api.v1.trash.response;

import com.stowbase.global.annotation.StowbaseDateTimeFormat;
import com.stowbase.resource.enums.ResourceType;
import com.stowbase.user.enums.UserStatus;

import java.time.Instant;

public record TrashListResponse
(
        Long trashSeq,
        Long resourceSeq,
        Integer userSeq,
        Integer ownerSeq,
        String ownerId,
        String ownerName,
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
        Integer deleteUserSeq,
        String deleteUserId,
        String deleteUserName,
        Integer deleteUserTenantSeq,
        String deleteUserTenantName,
        UserStatus deleteUserStatus,
        @StowbaseDateTimeFormat
        Instant deleteDate
)
{
}
