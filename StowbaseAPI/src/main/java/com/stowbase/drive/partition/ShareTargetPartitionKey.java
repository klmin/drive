package com.stowbase.drive.partition;

public record ShareTargetPartitionKey(int userSeq, long resourceSeq, int sharedByUserSeq) {}
