package com.stowbase.drive.application.trash.info;

import com.stowbase.drive.resource.enums.ResourceType;
import com.stowbase.identity.user.enums.UserStatus;
import java.time.Instant;

public record TrashListInfo(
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
        Instant resourceRegisterDate,
        String resourceUpdateUserId,
        String resourceUpdateUserName,
        UserStatus resourceUpdateUserStatus,
        Instant resourceUpdateDate,
        Integer deleteUserSeq,
        String deleteUserId,
        String deleteUserName,
        Integer deleteUserTenantSeq,
        String deleteUserTenantName,
        UserStatus deleteUserStatus,
        Instant deleteDate) {}
