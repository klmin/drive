package com.stowbase.drive.resource.global.service.impl;

import com.stowbase.drive.permission.service.PermissionAggregationService;
import com.stowbase.drive.resource.global.converter.ResourceGlobalConverter;
import com.stowbase.drive.resource.global.data.ResourceGlobalListData;
import com.stowbase.drive.resource.global.repository.ResourceGlobalQueryRepository;
import com.stowbase.drive.resource.global.service.ResourceGlobalFindService;
import com.stowbase.drive.resource.query.ResourceListQuery;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class DefaultResourceGlobalFindService implements ResourceGlobalFindService {

    private final ResourceGlobalConverter resourceGlobalConverter;
    private final ResourceGlobalQueryRepository resourceGlobalQueryRepository;
    private final PermissionAggregationService permissionAggregationService;

    @Override
    public List<ResourceGlobalListData> findAll(int requestUserSeq, ResourceListQuery query) {
        var list = resourceGlobalQueryRepository.findAll(query);
        return permissionAggregationService.mergeResourcesPermissionWithFarthest(
                requestUserSeq, list, resourceGlobalConverter::toResourceGlobalListData);
    }
}
