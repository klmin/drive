package com.thinkfree.drive.api.v1.resource.response;

import com.thinkfree.drive.global.annotation.DriveDateTimeFormat;
import io.swagger.v3.oas.annotations.media.Schema;
import com.thinkfree.drive.malware.model.MalwareScanStatus;
import com.thinkfree.drive.pii.detect.PiiLevel;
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
    String contentHighlight,
    @Schema(title = "Malware scan status", description = "Scan result of the file's current content: CLEAN, INFECTED, SKIPPED (too large to scan) or FAILED. Null for folders, files not scanned yet, or when scanning is off on this server. INFECTED files cannot be opened, downloaded or copied.")
    MalwareScanStatus malwareStatus,
    @Schema(title = "Personal data level", description = "Personal data found in the file's current content: HIGH (identity, card, account or passport numbers) or LOW (many phone numbers or email addresses). Null when none was found, the file was not scanned, for folders, or when detection is off for your organization.")
    PiiLevel piiLevel
)
{
}
