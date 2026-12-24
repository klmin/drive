package com.stowbase.drive.adapter.in.web.resource.summary.response;

import com.stowbase.content.docai.summary.SummaryStatus;
import com.stowbase.content.docai.summary.SummaryView;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

public record ResourceSummaryResponse(
        @Schema(
                title = "Status",
                description =
                        "READY: summary is available. NOT_GENERATED: request one with POST. RECOGNIZING: text in the image or scanned document is still being read; request again later. UNSUPPORTED, TOO_LARGE, EXTRACTION_FAILED: the file's text cannot be summarized.")
        SummaryStatus status,

        @Schema(
                title = "Summary",
                description = "Summary text (plain text with '- ' bullet lines). Present only when status is READY.")
        String summary,

        @Schema(title = "Model", description = "Model that produced the summary.")
        String model,

        @Schema(title = "Generated at") Instant generatedAt,

        @Schema(title = "Version number", description = "File version the summary belongs to.")
        Integer versionNumber,

        @Schema(
                title = "Truncated",
                description =
                        "True when the document was longer than the extraction limit and only its beginning was summarized.")
        boolean truncated) {

    public static ResourceSummaryResponse from(SummaryView view) {
        return new ResourceSummaryResponse(
                view.status(),
                view.summary(),
                view.model(),
                view.generatedAt(),
                view.versionNumber(),
                view.truncated());
    }
}
