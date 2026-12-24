package com.stowbase.drive.adapter.in.web.starred.request;

import com.stowbase.common.search.enums.SortOrder;
import com.stowbase.drive.resource.enums.FileType;
import com.stowbase.drive.resource.enums.ResourceType;
import com.stowbase.drive.starred.enums.StarredSortField;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import org.hibernate.validator.constraints.Length;

public record StarredListRequest(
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
                title = "Modified from",
                description = "Start of the modified-date range, in YYYY-MM-DD format. Send ed as well.")
        LocalDate sd,

        @Schema(
                title = "Modified through",
                description = "End of the modified-date range, in YYYY-MM-DD format. Send sd as well.")
        LocalDate ed,

        @Schema(
                title = "File category",
                description = "Filter by document, spreadsheet, presentation, PDF, image or note.")
        FileType ft,

        @Schema(
                title = "Sort field",
                description = "Field used to sort the result. Send so to choose ascending or descending order.")
        StarredSortField sb,

        @Schema(
                title = "Sort order",
                description =
                        "ASC sorts in ascending order; DESC sorts in descending order. Send sb to choose the field.")
        SortOrder so) {}
