package com.stowbase.drive.resource.share.service.impl;

import com.stowbase.drive.permission.service.PermissionAggregationService;
import com.stowbase.drive.resource.query.ResourceListQuery;
import com.stowbase.drive.resource.share.converter.ResourceShareConverter;
import com.stowbase.drive.resource.share.data.ResourceSharedListData;
import com.stowbase.drive.resource.share.repository.ResourceShareQueryRepository;
import com.stowbase.drive.resource.share.service.ResourceShareFindService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
@Slf4j
public class DefaultResourceShareFindService implements ResourceShareFindService {

    private final ResourceShareConverter resourceShareConverter;
    private final ResourceShareQueryRepository resourceShareQueryRepository;
    private final PermissionAggregationService permissionAggregationService;

    @Override
    public List<ResourceSharedListData> findAll(int requestUserSeq, ResourceListQuery query) {
        query.setRequestUserSeq(requestUserSeq);
        var resources = resourceShareQueryRepository.findAllByShared(query);
        return permissionAggregationService.mergeResourcesPermissionWithFarthest(
                requestUserSeq, resources, resourceShareConverter::toResourceSharedListData);
    }
}
