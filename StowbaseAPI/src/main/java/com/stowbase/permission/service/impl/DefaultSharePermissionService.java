package com.stowbase.permission.service.impl;

import com.stowbase.permission.enums.PermissionErrorCode;
import com.stowbase.permission.enums.SharePermissionType;
import com.stowbase.permission.service.SharePermissionFindService;
import com.stowbase.permission.service.SharePermissionService;
import com.stowbase.valid.StowbaseAssert;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class DefaultSharePermissionService implements SharePermissionService {
    
    private final SharePermissionFindService sharePermissionFindService;
    
    @Override
    public void authorize(SharePermissionType sharePermissionType, Long shareSeq, int userSeq, int requestUserSeq) {
        
        if(userSeq == requestUserSeq){
            return;
        }
        
        var resourcePermission = sharePermissionFindService.findResourcePermission(shareSeq, userSeq, requestUserSeq, false);
        
        var isShare = sharePermissionType.has(resourcePermission.getPermissions());
        StowbaseAssert.throwIfFalse(isShare, PermissionErrorCode.ACCESS_DENIED);
        
    }
}
