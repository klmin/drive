package com.stowbase.drive.adapter.in.web.resource.similar.request;

import com.stowbase.drive.permission.aspect.PermissionAwareResource;
import io.swagger.v3.oas.annotations.media.Schema;
import org.springframework.web.bind.annotation.PathVariable;

public record ResourceSimilarRequest(
        @Schema(
                title = "Resource ID",
                description =
                        "Numeric resourceSeq of the file to find similar documents for. Copy it from the file and folder list.")
        @PathVariable
        Long resourceSeq,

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
}
