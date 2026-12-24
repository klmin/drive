package com.stowbase.drive.partition;

public record PartitionKey(int sharedByUserSeq, long resourceSeq) {}
