package com.stowbase.drive.permission.service;

import com.stowbase.drive.permission.enums.SharePermissionType;

public interface SharePermissionService {

    void authorize(SharePermissionType type, Long shareSeq, int userSeq, int requestUserSeq);
}
