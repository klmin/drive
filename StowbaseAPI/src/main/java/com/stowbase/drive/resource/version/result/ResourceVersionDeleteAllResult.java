package com.stowbase.drive.resource.version.result;

import java.util.List;

public record ResourceVersionDeleteAllResult(List<String> deleteKeys, long totalSizeByte) {}
