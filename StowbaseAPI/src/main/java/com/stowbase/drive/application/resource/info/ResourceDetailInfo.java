package com.stowbase.drive.application.resource.info;

import com.stowbase.drive.resource.enums.ResourceType;
import com.stowbase.drive.resource.insight.DocumentLabels;
import com.stowbase.drive.resource.insight.MalwareScanStatus;
import com.stowbase.drive.resource.insight.PiiFinding;
import com.stowbase.identity.user.enums.UserStatus;
import java.time.Instant;

public record ResourceDetailInfo(
        Long resourceSeq,
        ResourceType resourceType,
        Long parentFolderSeq,
        String parentFolderName,
        String resourceName,
        String ext,
        Integer userSeq,
        Integer ownerSeq,
        UserStatus ownerStatus,
        String ownerId,
        String ownerName,
        Integer ownerTenantSeq,
        String ownerTenantName,
        String fullPathSeq,
        String fullPath,
        Long sizeByte,
        Boolean isLocked,
        Boolean canView,
        Boolean canEdit,
        Boolean canDownload,
        Boolean canUpload,
        Boolean canDelete,
        Boolean canShare,
        String resourceRegisterUserId,
        String resourceRegisterUserName,
        UserStatus resourceRegisterUserStatus,
        Instant resourceRegisterDate,
        String resourceUpdateUserId,
        String resourceUpdateUserName,
        UserStatus resourceUpdateUserStatus,
        Instant resourceUpdateDate,
        /** 지금 내용의 악성코드 검사 결과 — {@link ResourceListInfo#malwareStatus()} 와 같다 */
        MalwareScanStatus malwareStatus,
        /** 지금 내용의 민감정보 탐지 결과. 검사 전·폴더이거나 탐지가 꺼져 있으면 null */
        PiiFinding pii,
        /** 지금 내용에 AI 가 붙인 분류. 분류 전·폴더이거나 문서 AI 가 꺼져 있으면 null */
        DocumentLabels labels) {}
