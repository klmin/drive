package com.stowbase.permission.service;

import com.stowbase.permission.enums.SharePermissionType;

public interface SharePermissionService {
    
    void authorize(SharePermissionType type, Long shareSeq, int userSeq, int requestUserSeq);
}
