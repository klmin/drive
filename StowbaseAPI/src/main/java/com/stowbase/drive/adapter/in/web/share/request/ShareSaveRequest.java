package com.stowbase.drive.adapter.in.web.share.request;

import com.stowbase.drive.adapter.in.web.share.target.request.ShareTargetRequestItem;
import com.stowbase.drive.application.share.validation.ShareTargetValidationItem;
import com.stowbase.drive.application.share.validation.ShareValidationRequest;
import com.stowbase.drive.share.enums.ShareType;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.List;

public record ShareSaveRequest(
        @Schema(
                title = "Resource ID",
                description = "Numeric resourceSeq of the file or folder, returned by the file and folder list.")
        @NotNull
        Long rs,

        @Schema(
                title = "Share type",
                description =
                        "SPECIFIC_USERS shares with selected users; ORG_LINK uses an organization link; PUBLIC_LINK uses a public link.")
        @NotNull
        ShareType st,

        @Schema(
                title = "Allow viewing",
                description =
                        "Link permission: lets people the link reaches (users in your organization for ORG_LINK, anyone for PUBLIC_LINK) view the item. Required when st is ORG_LINK or PUBLIC_LINK; ignored for SPECIFIC_USERS. Must be true.")
        Boolean cv,

        @Schema(
                title = "Allow editing",
                description =
                        "Link permission: lets people the link reaches (users in your organization for ORG_LINK, anyone for PUBLIC_LINK) edit the item. Required when st is ORG_LINK or PUBLIC_LINK; ignored for SPECIFIC_USERS.")
        Boolean ce,

        @Schema(
                title = "Allow downloading",
                description =
                        "Link permission: lets people the link reaches (users in your organization for ORG_LINK, anyone for PUBLIC_LINK) download the item. Required when st is ORG_LINK or PUBLIC_LINK; ignored for SPECIFIC_USERS.")
        Boolean cd,

        @Schema(
                title = "Allow uploading",
                description =
                        "Link permission: lets people the link reaches (users in your organization for ORG_LINK, anyone for PUBLIC_LINK) upload files to the folder. Required when st is ORG_LINK or PUBLIC_LINK; ignored for SPECIFIC_USERS. Can be true only for folders shared with ORG_LINK.")
        Boolean cu,

        @Schema(
                title = "Allow resharing",
                description =
                        "Link permission for resharing. Required when st is ORG_LINK or PUBLIC_LINK; ignored for SPECIFIC_USERS. Links cannot grant resharing, so send false.")
        Boolean cs,

        @Schema(title = "Share recipients", description = "Add each recipient's user ID and permissions.") @Valid
        List<ShareTargetRequestItem> ts,

        @Schema(
                title = "Personal data acknowledged",
                description =
                        "Set true to confirm sharing outside the organization a file or folder in which high-risk personal data was found. Send it only after the request failed with PII_001 and the user confirmed.")
        Boolean pa)
        implements ShareValidationRequest {

    @Override
    public ShareType shareType() {
        return st;
    }

    @Override
    public Boolean canView() {
        return cv;
    }

    @Override
    public Boolean canEdit() {
        return ce;
    }

    @Override
    public Boolean canDownload() {
        return cd;
    }

    @Override
    public Boolean canUpload() {
        return cu;
    }

    @Override
    public Boolean canShare() {
        return cs;
    }

    @Override
    public List<? extends ShareTargetValidationItem> targets() {
        return ts;
    }
}
