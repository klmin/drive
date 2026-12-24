package com.stowbase.content.adapter.in.web.admin.pii.response;

import com.stowbase.common.annotation.StowbaseDateTimeFormat;
import com.stowbase.drive.resource.insight.PiiType;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.Map;

public record PiiHighFileResponse(
        @Schema(description = "Owner's numeric userSeq.") int userSeq,
        String userId,
        String userName,
        long resourceSeq,
        String fileName,

        @Schema(description = "Path of the folder that holds the file. Null at the drive root.")
        String folderPath,

        @Schema(description = "Number of matches by type. The values themselves are never stored.")
        Map<PiiType, Integer> counts,

        @Schema(description = "Page where high-risk data was first found. Null for formats without pages.")
        Integer firstPage,

        @Schema(description = "Only the beginning of a long text was scanned.")
        boolean truncated,

        @StowbaseDateTimeFormat Instant scannedAt) {}
