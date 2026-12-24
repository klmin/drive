package com.stowbase.drive.resource.global.service;

import com.stowbase.drive.resource.global.data.ResourceGlobalListData;
import com.stowbase.drive.resource.query.ResourceListQuery;
import java.util.List;

public interface ResourceGlobalFindService {

    List<ResourceGlobalListData> findAll(int requestUserSeq, ResourceListQuery query);
}
