package com.stowbase.content.adapter.in.web.compare.request;

import com.stowbase.drive.permission.aspect.PermissionAwareResource;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import org.springframework.web.bind.annotation.PathVariable;

public record VersionCompareRequest(
        @Schema(
                title = "Resource ID",
                description = "Numeric resourceSeq of the file. Copy it from the file and folder list.")
        @PathVariable
        Long resourceSeq,

        @Schema(
                title = "Shared-by user ID",
                description =
                        "User ID of the Drive that holds the item: sharedByUserSeq from the shared, starred, recent or pinned-folder list, or userSeq from the file and folder list or detail (not ownerSeq). Leave unset for items in your own Drive.")
        Integer ss,

        @Schema(
                title = "Earlier version ID",
                description = "resourceVersionSeq of the earlier version. Copy it from the version list for this file.")
        @NotNull
        Long from,

        @Schema(
                title = "Later version ID",
                description = "resourceVersionSeq of the later version. Leave unset for the current version.")
        Long to)
        implements PermissionAwareResource {

    @Override
    public Integer sharedByUserSeq() {
        return ss;
    }
}
