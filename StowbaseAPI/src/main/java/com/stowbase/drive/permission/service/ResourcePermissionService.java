package com.stowbase.drive.permission.service;

import com.stowbase.drive.partition.PartitionKey;
import com.stowbase.drive.permission.enums.SharePermissionType;
import com.stowbase.drive.permission.support.RequestActor;
import java.util.List;

public interface ResourcePermissionService {

    void checkPermission(
            SharePermissionType type, Long resourceSeq, int ownerUserSeq, RequestActor actor, Boolean isDelete);

    void authorize(SharePermissionType type, Long resourceSeq, int ownerUserSeq, RequestActor actor, Boolean isDelete);

    void checkPermissions(SharePermissionType type, List<PartitionKey> keys, RequestActor actor, Boolean isDelete);
}
