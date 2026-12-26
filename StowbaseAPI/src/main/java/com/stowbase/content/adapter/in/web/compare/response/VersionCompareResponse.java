package com.stowbase.content.adapter.in.web.compare.response;

import com.stowbase.content.docai.compare.CompareStatus;
import com.stowbase.content.docai.compare.SheetChange;
import com.stowbase.content.docai.compare.TextChange;
import com.stowbase.content.docai.compare.VersionComparison;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

public record VersionCompareResponse(
        @Schema(
                title = "Status",
                description =
                        "COMPARED: the text was compared; no changes means the text is the same. UNSUPPORTED: the file type has no text to compare. TOO_LARGE: a version exceeds the size or text limit. NO_TEXT: a scanned PDF without text. EXTRACTION_FAILED: a version is encrypted or damaged, or took too long to read.")
        @NonNull
        CompareStatus status,

        @Schema(title = "Earlier version number") int fromVersion,

        @Schema(
                title = "Later version number",
                description =
                        "Version that was compared. For the current version, it can be newer than the one in a version list fetched earlier.")
        int toVersion,

        @Schema(
                title = "Changes",
                description =
                        "Changed parts in document order. Spacing and line breaks are ignored. Empty for a spreadsheet compared by cell.")
        @NonNull
        List<@NonNull Change> changes,

        @Schema(
                title = "Changed sheets",
                description =
                        "Changed cells of an Excel file, grouped by sheet. Displayed values are compared; formulas, formatting, comments and shapes are not. Empty for other file types.")
        @NonNull
        List<@NonNull Sheet> sheets,

        @Schema(title = "More", description = "True when later changes were left out because there are too many.")
        boolean more) {

    @Schema(name = "VersionTextChange")
    public record Change(@NonNull List<@NonNull Segment> segments) {}

    @Schema(name = "VersionTextSegment")
    public record Segment(
            TextChange.@NonNull Type type, @NonNull String text) {}

    @Schema(name = "VersionSheetChange")
    public record Sheet(
            @NonNull String name,

            @Schema(title = "Previous sheet name", description = "Set when the sheet was renamed.") @Nullable
            String previousName,

            @Schema(
                    title = "Type",
                    description =
                            "INSERTED: a new sheet. DELETED: a removed sheet. EQUAL: the sheet is in both versions and some of its contents differ.")
            TextChange.@NonNull Type type,

            @Schema(title = "Columns", description = "Columns that were inserted or deleted as a whole.") @NonNull
            List<@NonNull Column> columns,

            @NonNull List<@NonNull Row> rows) {}

    @Schema(name = "VersionSheetColumn")
    public record Column(
            TextChange.@NonNull Type type,

            @Schema(
                    title = "Column name",
                    description = "Such as A or AB. For a deleted column, its name in the earlier version.")
            @NonNull
            String column,

            @Schema(title = "First value") @NonNull String header,

            @Schema(title = "Cells", description = "Number of cells with a value.")
            int cells) {}

    @Schema(name = "VersionSheetRow")
    public record Row(
            @Schema(title = "Earlier row number", description = "Unset for an inserted row.") @Nullable
            Integer beforeRow,

            @Schema(title = "Later row number", description = "Unset for a deleted row.") @Nullable
            Integer afterRow,

            @Schema(
                    title = "Cells",
                    description = "Changed cells, with a few unchanged cells that show which row it is.")
            @NonNull
            List<@NonNull Cell> cells) {}

    @Schema(name = "VersionSheetCell")
    public record Cell(@NonNull String column, @NonNull List<@NonNull Segment> segments) {}

    public static VersionCompareResponse from(VersionComparison comparison) {
        return new VersionCompareResponse(
                comparison.status(),
                comparison.fromVersion(),
                comparison.toVersion(),
                comparison.changes().stream()
                        .map(change -> new Change(segments(change.segments())))
                        .toList(),
                comparison.sheets().stream().map(VersionCompareResponse::sheet).toList(),
                comparison.more());
    }

    private static Sheet sheet(SheetChange change) {
        return new Sheet(
                change.name(),
                change.previousName(),
                change.type(),
                change.columns().stream()
                        .map(c -> new Column(c.type(), c.column(), c.header(), c.cells()))
                        .toList(),
                change.rows().stream()
                        .map(row -> new Row(
                                row.beforeRow(),
                                row.afterRow(),
                                row.cells().stream()
                                        .map(cell -> new Cell(cell.column(), segments(cell.segments())))
                                        .toList()))
                        .toList());
    }

    private static List<Segment> segments(List<TextChange.Segment> segments) {
        return segments.stream()
                .map(segment -> new Segment(segment.type(), segment.text()))
                .toList();
    }
}
