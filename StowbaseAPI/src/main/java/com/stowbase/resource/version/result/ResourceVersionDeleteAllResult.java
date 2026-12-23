package com.stowbase.resource.version.result;

import java.util.List;

public record ResourceVersionDeleteAllResult(
        List<String> deleteKeys,
        long totalSizeByte
) {
}
