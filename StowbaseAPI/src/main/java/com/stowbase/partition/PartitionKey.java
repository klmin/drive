package com.stowbase.partition;

public record PartitionKey
(
        int sharedByUserSeq,
        long resourceSeq
)
{
}
