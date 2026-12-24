package com.stowbase.drive.resource.version.service.impl;

import com.stowbase.common.valid.StowbaseAssert;
import com.stowbase.drive.resource.data.ResourceStorageKeyData;
import com.stowbase.drive.resource.data.ResourceUsageSummaryData;
import com.stowbase.drive.resource.version.data.ResourceVersionData;
import com.stowbase.drive.resource.version.data.ResourceVersionKeyData;
import com.stowbase.drive.resource.version.data.ResourceVersionWithResourceData;
import com.stowbase.drive.resource.version.exception.ResourceVersionErrorCode;
import com.stowbase.drive.resource.version.query.ResourceVersionFindQuery;
import com.stowbase.drive.resource.version.query.ResourceVersionListQuery;
import com.stowbase.drive.resource.version.repository.ResourceVersionQueryRepository;
import com.stowbase.drive.resource.version.service.ResourceVersionFindService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DefaultResourceVersionFindService implements ResourceVersionFindService {

    private final ResourceVersionQueryRepository resourceVersionQueryRepository;

    @Override
    public List<ResourceVersionData> findAll(ResourceVersionListQuery query) {
        return resourceVersionQueryRepository.findAll(query);
    }

    @Override
    public Long countAll(ResourceVersionListQuery query) {
        return resourceVersionQueryRepository.countAll(query);
    }

    @Override
    public List<ResourceVersionKeyData> findAllByResource(ResourceVersionListQuery query) {
        return resourceVersionQueryRepository.findAllByResource(query);
    }

    @Override
    public List<ResourceVersionKeyData> findAllByResourceList(ResourceVersionListQuery query) {
        return resourceVersionQueryRepository.findAllByResourceList(query);
    }

    @Override
    public ResourceVersionWithResourceData findResourceVersionWithResource(ResourceVersionFindQuery query) {
        var data = resourceVersionQueryRepository.findResourceVersionWithResource(query);
        StowbaseAssert.throwIfNull(data, ResourceVersionErrorCode.NOT_FOUND);
        return data;
    }

    @Override
    public ResourceVersionKeyData findResourceVersion(ResourceVersionFindQuery query) {
        var data = resourceVersionQueryRepository.findResourceVersion(query);
        StowbaseAssert.throwIfNull(data, ResourceVersionErrorCode.NOT_FOUND);
        return data;
    }

    @Override
    public List<ResourceStorageKeyData> findStorageKeysByUserSeqList(List<Integer> userSeqList) {
        return resourceVersionQueryRepository.findStorageKeysByUserSeqList(userSeqList);
    }

    @Override
    public ResourceUsageSummaryData findUsageSummaryByUserSeq(int userSeq) {
        return resourceVersionQueryRepository.findUsageSummaryByUserSeq(userSeq);
    }
}
