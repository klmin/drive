package com.stowbase.content.pii.scan;

import com.stowbase.drive.resource.insight.PiiLevel;
import com.stowbase.drive.resource.insight.PiiType;
import java.time.Instant;
import java.util.Map;

/** tb_pii_scan 한 행 — 내용(key) 하나의 결과 */
public record PiiScan(
        String contentKey,
        int userSeq,
        long resourceSeq,
        PiiLevel level,
        Map<PiiType, Integer> counts,
        Integer firstPage,
        boolean truncated,
        int detectorVersion,
        Instant scannedAt) {

    public PiiScan {
        counts = Map.copyOf(counts);
    }
}
