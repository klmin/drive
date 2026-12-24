package com.stowbase.drive.permission.converter;

import com.stowbase.drive.partition.PartitionKey;
import com.stowbase.drive.permission.query.ResourcePermissionQuery;
import com.stowbase.drive.permission.query.ResourcesPermissionQuery;
import java.util.List;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface PermissionConverter {

    ResourcePermissionQuery toResourcePermissionQuery(Integer userSeq, PartitionKey key, Boolean isDelete);

    ResourcesPermissionQuery toResourcesPermissionQuery(Integer userSeq, List<PartitionKey> keys, Boolean isDelete);
}
