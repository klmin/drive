package com.stowbase.resource.version.service;

import com.stowbase.resource.data.ResourceStorageKeyData;
import com.stowbase.resource.data.ResourceUsageSummaryData;
import com.stowbase.resource.version.data.ResourceVersionData;
import com.stowbase.resource.version.data.ResourceVersionWithResourceData;
import com.stowbase.resource.version.data.ResourceVersionKeyData;
import com.stowbase.resource.version.query.ResourceVersionFindQuery;
import com.stowbase.resource.version.query.ResourceVersionListQuery;

import java.util.List;


public interface ResourceVersionFindService {
    
    List<ResourceVersionData> findAll(ResourceVersionListQuery query);
    Long countAll(ResourceVersionListQuery query);
    List<ResourceVersionKeyData> findAllByResource(ResourceVersionListQuery query);
    List<ResourceVersionKeyData> findAllByResourceList(ResourceVersionListQuery query);
    ResourceVersionWithResourceData findResourceVersionWithResource(ResourceVersionFindQuery query);
    ResourceVersionKeyData findResourceVersion(ResourceVersionFindQuery query);
    List<ResourceStorageKeyData> findStorageKeysByUserSeqList(List<Integer> userSeqList);
    ResourceUsageSummaryData findUsageSummaryByUserSeq(int userSeq);
    
}
