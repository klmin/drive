package com.stowbase.drive.permission.aspect;

public interface PermissionAwareResource {
    Integer sharedByUserSeq();

    Long resourceSeq();
}
