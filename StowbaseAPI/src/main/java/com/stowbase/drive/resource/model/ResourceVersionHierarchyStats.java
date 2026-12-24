package com.stowbase.drive.resource.model;

import java.util.Set;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;

@AllArgsConstructor(access = AccessLevel.PRIVATE)
@Getter
public class ResourceVersionHierarchyStats {

    private final Long totalSizeByte;
    private final Set<Long> resourceSeqList;
    private final Set<Long> fileResourceSeqList;
    private final Boolean hasVersion;

    public static ResourceVersionHierarchyStats create(
            Long totalSizeByte, Set<Long> resourceSeqList, Set<Long> fileResourceSeqList, Boolean hasVersion) {
        return new ResourceVersionHierarchyStats(totalSizeByte, resourceSeqList, fileResourceSeqList, hasVersion);
    }
}
