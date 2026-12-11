package com.thinkfree.drive.api.v1.resource.response;

import com.thinkfree.drive.global.annotation.DriveDateTimeFormat;
import io.swagger.v3.oas.annotations.media.Schema;
import com.thinkfree.drive.resource.enums.ResourceLocation;
import com.thinkfree.drive.resource.enums.ResourceType;
import com.thinkfree.drive.user.enums.UserStatus;

import java.time.Instant;

public record ResourceListResponse
(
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
    @DriveDateTimeFormat
    Instant resourceRegisterDate,
    String resourceUpdateUserId,
    String resourceUpdateUserName,
    UserStatus resourceUpdateUserStatus,
    @DriveDateTimeFormat
    Instant resourceUpdateDate,
    @DriveDateTimeFormat
    Instant recentUpdateDate,
    ResourceLocation resourceLocation,
    @Schema(title = "Content highlight", description = "Full search (st=ALL) with content search on: the matching part of the file's text. Text is HTML-escaped and matched words are wrapped in <em></em>. Null when the item matched by name only.")
    String contentHighlight
)
{
}
