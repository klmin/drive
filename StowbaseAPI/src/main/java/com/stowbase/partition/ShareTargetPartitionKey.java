    package com.stowbase.partition;
    
    public record ShareTargetPartitionKey
    (
        int userSeq,
        long resourceSeq,
        int sharedByUserSeq
    )
    {
    }
