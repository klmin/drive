package com.stowbase.drive.resource.share.service;

import com.stowbase.drive.resource.query.ResourceListQuery;
import com.stowbase.drive.resource.share.data.ResourceSharedListData;
import java.util.List;

public interface ResourceShareFindService {

    List<ResourceSharedListData> findAll(int requestUserSeq, ResourceListQuery query);
}
