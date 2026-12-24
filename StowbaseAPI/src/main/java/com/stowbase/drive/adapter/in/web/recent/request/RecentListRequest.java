package com.stowbase.drive.adapter.in.web.recent.request;

import com.stowbase.drive.resource.enums.FileType;
import com.stowbase.drive.resource.enums.ResourceType;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import org.hibernate.validator.constraints.Length;

public record RecentListRequest(
        @Schema(
                title = "Resource type",
                description = "Choose FILE or FOLDER to filter the list. Leave unset to include both.")
        ResourceType rt,

        @Schema(
                title = "Owner account email",
                description = "Filter by the owner's sign-in account ID (email address).")
        @Length(max = 254)
        String oi,

        @Schema(
                title = "Last recorded from",
                description =
                        "Start of the range of dates the item was last recorded as recent, in YYYY-MM-DD format. Stowbase web records an item when you open it; API callers record it with Record a recent item. Send ed as well.")
        LocalDate sd,

        @Schema(
                title = "Last recorded through",
                description =
                        "End of the range of dates the item was last recorded as recent, in YYYY-MM-DD format. Send sd as well.")
        LocalDate ed,

        @Schema(
                title = "File category",
                description = "Filter by document, spreadsheet, presentation, PDF, image or note.")
        FileType ft) {}
