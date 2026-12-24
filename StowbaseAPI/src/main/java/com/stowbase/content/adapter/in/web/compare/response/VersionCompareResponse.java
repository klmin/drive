package com.stowbase.content.adapter.in.web.compare.response;

import com.stowbase.content.docai.compare.CompareStatus;
import com.stowbase.content.docai.compare.TextChange;
import com.stowbase.content.docai.compare.VersionComparison;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import org.jspecify.annotations.NonNull;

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
                description = "Changed parts in document order. Spacing and line breaks are ignored.")
        @NonNull
        List<@NonNull Change> changes,

        @Schema(title = "More", description = "True when later changes were left out because there are too many.")
        boolean more) {

    @Schema(name = "VersionTextChange")
    public record Change(@NonNull List<@NonNull Segment> segments) {}

    @Schema(name = "VersionTextSegment")
    public record Segment(
            TextChange.@NonNull Type type, @NonNull String text) {}

    public static VersionCompareResponse from(VersionComparison comparison) {
        return new VersionCompareResponse(
                comparison.status(),
                comparison.fromVersion(),
                comparison.toVersion(),
                comparison.changes().stream()
                        .map(change -> new Change(change.segments().stream()
                                .map(segment -> new Segment(segment.type(), segment.text()))
                                .toList()))
                        .toList(),
                comparison.more());
    }
}
