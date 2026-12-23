package com.stowbase.permission.converter;

import com.stowbase.partition.PartitionKey;
import com.stowbase.permission.query.ResourcePermissionQuery;
import com.stowbase.permission.query.ResourcesPermissionQuery;
import org.mapstruct.Mapper;

import java.util.List;

@Mapper(componentModel = "spring")
public interface PermissionConverter {

    ResourcePermissionQuery toResourcePermissionQuery(Integer userSeq, PartitionKey key, Boolean isDelete);
    ResourcesPermissionQuery toResourcesPermissionQuery(Integer userSeq, List<PartitionKey> keys, Boolean isDelete);

}
