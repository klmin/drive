package com.stowbase.drive.partition;

public interface PartitionKeyProvider {
    Integer getSharedByUserSeq();

    Long getResourceSeq();
}
