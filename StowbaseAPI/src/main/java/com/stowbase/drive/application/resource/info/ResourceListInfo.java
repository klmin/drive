package com.stowbase.drive.application.resource.info;

import com.stowbase.drive.resource.enums.ResourceLocation;
import com.stowbase.drive.resource.enums.ResourceType;
import com.stowbase.drive.resource.insight.MalwareScanStatus;
import com.stowbase.drive.resource.insight.PiiLevel;
import com.stowbase.identity.user.enums.UserStatus;
import java.time.Instant;

public record ResourceListInfo(
        Long resourceSeq,
        ResourceType resourceType,
        Long parentFolderSeq,
        String parentFolderName,
        String resourceName,
        String ext,
        Integer userSeq,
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
        Boolean isShared,
        Long shareSeq,
        Long shareTargetSeq,
        Long shareResourceSeq,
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
        Instant recentUpdateDate,
        ResourceLocation resourceLocation,
        /** 전체 검색에서 본문이 맞은 부분(HTML 이스케이프 + &lt;em&gt;). 그 밖에는 null */
        String contentHighlight,
        /** 지금 내용의 악성코드 검사 결과. 결과가 없거나(검사 전·폴더) 서버가 검사하지 않으면 null */
        MalwareScanStatus malwareStatus,
        /** 지금 내용의 민감정보 등급(LOW·HIGH). 없음·검사 전·폴더이거나 탐지가 꺼져 있으면 null */
        PiiLevel piiLevel) {}
