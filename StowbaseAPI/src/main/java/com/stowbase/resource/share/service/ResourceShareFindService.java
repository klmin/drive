package com.stowbase.resource.share.service;

import com.stowbase.resource.query.ResourceListQuery;
import com.stowbase.resource.share.data.ResourceSharedListData;

import java.util.List;


public interface ResourceShareFindService {
    
    List<ResourceSharedListData> findAll(int requestUserSeq, ResourceListQuery query);
    
    
}
