package com.thinkfree.drive.api.v1.resource.response;

import com.thinkfree.drive.docai.label.DocumentTag;
import com.thinkfree.drive.docai.label.DocumentType;
import com.thinkfree.drive.global.annotation.DriveDateTimeFormat;
import com.thinkfree.drive.malware.model.MalwareScanStatus;
import com.thinkfree.drive.pii.detect.PiiLevel;
import com.thinkfree.drive.pii.detect.PiiType;
import com.thinkfree.drive.resource.enums.ResourceType;
import com.thinkfree.drive.user.enums.UserStatus;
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
        @DriveDateTimeFormat Instant resourceRegisterDate,
        String resourceUpdateUserId,
        String resourceUpdateUserName,
        UserStatus resourceUpdateUserStatus,
        @DriveDateTimeFormat Instant resourceUpdateDate,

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
