package com.stowbase.partition;

public interface PartitionKeyProvider {
    Integer getSharedByUserSeq();

    Long getResourceSeq();
}
