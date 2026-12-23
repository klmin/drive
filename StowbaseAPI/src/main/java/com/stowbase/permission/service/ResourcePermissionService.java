package com.stowbase.permission.service;

import com.stowbase.partition.PartitionKey;
import com.stowbase.permission.enums.SharePermissionType;
import com.stowbase.permission.support.RequestActor;
import java.util.List;

public interface ResourcePermissionService {

    void checkPermission(
            SharePermissionType type, Long resourceSeq, int ownerUserSeq, RequestActor actor, Boolean isDelete);

    void authorize(SharePermissionType type, Long resourceSeq, int ownerUserSeq, RequestActor actor, Boolean isDelete);

    void checkPermissions(SharePermissionType type, List<PartitionKey> keys, RequestActor actor, Boolean isDelete);
}
