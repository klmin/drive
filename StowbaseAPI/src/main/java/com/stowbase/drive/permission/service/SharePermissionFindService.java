package com.stowbase.drive.permission.service;

import com.stowbase.common.valid.StowbaseAssert;
import com.stowbase.drive.permission.converter.SharePermissionConverter;
import com.stowbase.drive.permission.enums.PermissionErrorCode;
import com.stowbase.drive.permission.model.ResourcePermission;
import com.stowbase.drive.permission.repository.SharePermissionQueryRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class SharePermissionFindService {

    private final SharePermissionConverter sharePermissionConverter;
    private final SharePermissionQueryRepository sharePermissionQueryRepository;

    public ResourcePermission findResourcePermission(Long shareSeq, int userSeq, int requestUserSeq, Boolean isDelete) {
        var query = sharePermissionConverter.toSharePermissionQuery(shareSeq, userSeq, requestUserSeq, isDelete);
        var data = sharePermissionQueryRepository.findSharePermission(query);
        StowbaseAssert.throwIfNull(data, PermissionErrorCode.RESOURCE_NOT_SHARED);
        return ResourcePermission.from(data, requestUserSeq);
    }
}
