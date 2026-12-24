package com.stowbase.drive.adapter.in.web.starred.request;

import com.stowbase.drive.permission.aspect.PermissionAwareResource;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

public record StarredSaveRequest(
        @Schema(
                title = "Resource ID",
                description = "Numeric resourceSeq of the file or folder, returned by the file and folder list.")
        @NotNull
        Long rs,

        @Schema(
                title = "Shared-by user ID",
                description =
                        "User ID of the Drive that holds the item: sharedByUserSeq from the shared, starred, recent or pinned-folder list, or userSeq from the file and folder list or detail (not ownerSeq). Leave unset for items in your own Drive.")
        Integer ss)
        implements PermissionAwareResource {
    @Override
    public Integer sharedByUserSeq() {
        return ss;
    }

    @Override
    public Long resourceSeq() {
        return rs;
    }
}
