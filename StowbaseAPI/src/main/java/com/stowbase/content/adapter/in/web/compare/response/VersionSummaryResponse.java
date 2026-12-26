package com.stowbase.content.adapter.in.web.compare.response;

import com.stowbase.content.docai.compare.CompareStatus;
import com.stowbase.content.docai.compare.VersionSummary;
import io.swagger.v3.oas.annotations.media.Schema;
import org.jspecify.annotations.NonNull;

public record VersionSummaryResponse(
        @Schema(title = "Status", description = "Same values as the comparison of the two versions.") @NonNull
        CompareStatus status,

        @Schema(title = "Earlier version number") int fromVersion,

        @Schema(
                title = "Later version number",
                description =
                        "Version that was compared. For the current version, it can be newer than the one in a version list fetched earlier.")
        int toVersion,

        @Schema(
                title = "Summary",
                description =
                        "What changed, as plain text with '- ' bullet lines. Null when the text could not be compared or is the same.")
        String summary,

        @Schema(
                title = "Partial",
                description = "True when only the earlier part was summarized because there are too many changes.")
        boolean partial) {

    public static VersionSummaryResponse from(VersionSummary summary) {
        return new VersionSummaryResponse(
                summary.status(), summary.fromVersion(), summary.toVersion(), summary.summary(), summary.partial());
    }
}
