package com.stowbase.drive.adapter.in.web.resource.response;

import com.stowbase.common.annotation.StowbaseDateTimeFormat;
import com.stowbase.drive.resource.enums.ResourceType;
import com.stowbase.drive.resource.insight.DocumentTag;
import com.stowbase.drive.resource.insight.DocumentType;
import com.stowbase.drive.resource.insight.MalwareScanStatus;
import com.stowbase.drive.resource.insight.PiiLevel;
import com.stowbase.drive.resource.insight.PiiType;
import com.stowbase.identity.user.enums.UserStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import java.util.Map;

public record ResourceDetailResponse(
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
        @StowbaseDateTimeFormat Instant resourceRegisterDate,
        String resourceUpdateUserId,
        String resourceUpdateUserName,
        UserStatus resourceUpdateUserStatus,
        @StowbaseDateTimeFormat Instant resourceUpdateDate,

        @Schema(
                title = "Malware scan status",
                description =
                        "Scan result of the file's current content: CLEAN, INFECTED, SKIPPED or FAILED. Null for folders, files not scanned yet, or when scanning is off on this server.")
        MalwareScanStatus malwareStatus,

        @Schema(
                title = "Personal data",
                description =
                        "Personal data detection result of the file's current content: level (NONE, LOW, HIGH), counts by type, the first page where it was found and whether only the beginning was scanned. Values themselves are never stored. Null for folders, files not scanned, or when detection is off for your organization.")
        Pii pii,

        @Schema(
                title = "AI labels",
                description =
                        "Document type and topic tags that AI chose from fixed lists for the file's current content. Null for folders, files not labelled yet, files blocked by malware scanning, or when document AI is off for your organization.")
        Labels labels) {

    public record Pii(PiiLevel level, Map<PiiType, Integer> counts, Integer firstPage, boolean truncated) {}

    public record Labels(DocumentType type, List<DocumentTag> tags) {}
}
