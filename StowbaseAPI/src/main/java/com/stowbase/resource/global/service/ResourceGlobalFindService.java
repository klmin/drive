package com.stowbase.resource.global.service;

import com.stowbase.resource.global.data.ResourceGlobalListData;
import com.stowbase.resource.query.ResourceListQuery;

import java.util.List;

public interface ResourceGlobalFindService {
    
    List<ResourceGlobalListData> findAll(int requestUserSeq, ResourceListQuery query);
}
