package com.stowbase.drive.resource.service.impl;

import com.stowbase.common.valid.StowbaseAssert;
import com.stowbase.drive.partition.PartitionKey;
import com.stowbase.drive.resource.converter.ResourceConverter;
import com.stowbase.drive.resource.data.ResourceData;
import com.stowbase.drive.resource.data.ResourceDeleteParentData;
import com.stowbase.drive.resource.data.ResourceDetailData;
import com.stowbase.drive.resource.data.ResourceExistsData;
import com.stowbase.drive.resource.data.ResourceHierarchyData;
import com.stowbase.drive.resource.data.ResourcePathData;
import com.stowbase.drive.resource.data.ResourceStorageKeyData;
import com.stowbase.drive.resource.data.ResourceTokenAccessData;
import com.stowbase.drive.resource.data.ResourceTreeData;
import com.stowbase.drive.resource.data.ResourceUsageSummaryData;
import com.stowbase.drive.resource.data.ResourceVersionHierarchyData;
import com.stowbase.drive.resource.exception.ResourceErrorCode;
import com.stowbase.drive.resource.query.ResourceDeleteParentListQuery;
import com.stowbase.drive.resource.query.ResourceExistsQuery;
import com.stowbase.drive.resource.query.ResourceFindQuery;
import com.stowbase.drive.resource.query.ResourceHierarchyQuery;
import com.stowbase.drive.resource.query.ResourceListQuery;
import com.stowbase.drive.resource.query.ResourcePathQuery;
import com.stowbase.drive.resource.repository.ResourceQueryRepository;
import com.stowbase.drive.resource.service.ResourceFindService;
import com.stowbase.drive.resource.version.service.ResourceVersionFindService;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DefaultResourceFindService implements ResourceFindService {

    private final ResourceConverter resourceConverter;
    private final ResourceQueryRepository resourceQueryRepository;
    private final ResourceVersionFindService resourceVersionFindService;

    @Override
    public List<ResourceData> findAll(ResourceListQuery query) {
        return resourceQueryRepository.findAll(query);
    }

    @Override
    public void existsResourceName(ResourceExistsQuery query) {
        var result = resourceQueryRepository.existsResourceName(query);
        StowbaseAssert.throwIfTrue(result, ResourceErrorCode.CONFLICT);
    }

    @Override
    public ResourceExistsData findResourceByExists(ResourceExistsQuery query) {
        return resourceQueryRepository.findResourceByExists(query);
    }

    @Override
    public ResourceDetailData findDetail(ResourceFindQuery query) {
        var resource = resourceQueryRepository.findDetail(query);
        StowbaseAssert.throwIfNull(
                resource, ResourceErrorCode.NOT_FOUND, Map.of("resourceSeq", query.getResourceSeq()));
        return resource;
    }

    @Override
    public ResourceDetailData findDetailOrNull(ResourceFindQuery query) {
        return resourceQueryRepository.findDetail(query);
    }

    /** PK 한 행 조회 + null 판정(같은 조건의 count 쿼리와 비용 같음 — 메서드를 늘리지 않음, 단계 3 User 와 같은 방침) */
    @Override
    public boolean existsByResource(ResourceFindQuery query) {
        return resourceQueryRepository.findDetail(query) != null;
    }

    @Override
    public boolean existsByShareToken(String shareToken) {
        return resourceQueryRepository.existsByShareToken(shareToken);
    }

    @Override
    public ResourceTokenAccessData findResourceByShareToken(String shareToken, boolean isDelete) {
        return resourceQueryRepository.findResourceByShareToken(shareToken, isDelete);
    }

    @Override
    public ResourceData findByIdAndIsDelete(ResourceFindQuery query) {
        var entity = resourceQueryRepository.findByIdAndIsDelete(query);
        StowbaseAssert.throwIfNull(entity, ResourceErrorCode.NOT_FOUND);
        return entity;
    }

    @Override
    public List<ResourceDeleteParentData> findAllByDeleteParentFolderSeq(ResourceDeleteParentListQuery query) {
        return resourceQueryRepository.findAllByDeleteParentFolderSeq(query);
    }

    @Override
    public List<ResourceHierarchyData> findResourceHierarchy(ResourceHierarchyQuery query) {
        var resources = resourceQueryRepository.findResourceHierarchy(query);
        StowbaseAssert.throwIfEmpty(resources, ResourceErrorCode.NOT_FOUND);
        return resources;
    }

    @Override
    public List<ResourceHierarchyData> findResourceHierarchyByPartitionKeys(List<PartitionKey> keys, Boolean isDelete) {
        var query = resourceConverter.toResourceHierarchyPartitionKeysQuery(keys, isDelete);
        var hierarchies = resourceQueryRepository.findResourceHierarchyByPartitionKeys(query);
        StowbaseAssert.throwIfEmpty(hierarchies, ResourceErrorCode.NOT_FOUND);
        return hierarchies;
    }

    @Override
    public List<ResourceVersionHierarchyData> findResourceVersionsByFolderHierarchy(long resourceSeq, int userSeq) {
        var query = resourceConverter.toResourceVersionHierarchyQuery(resourceSeq, userSeq);
        return resourceQueryRepository.findResourceVersionsByFolderHierarchy(query);
    }

    @Override
    public List<ResourceTreeData> findResourceTree(ResourceFindQuery query) {
        return resourceQueryRepository.findResourceTree(query);
    }

    @Override
    public List<ResourcePathData> findFolderAndDescendants(ResourcePathQuery query) {
        var list = resourceQueryRepository.findFolderAndDescendants(query);
        StowbaseAssert.throwIfEmpty(list, ResourceErrorCode.NOT_FOUND);
        return list;
    }

    @Override
    public List<ResourceStorageKeyData> findStorageKeysByUserSeqList(List<Integer> userSeqList) {
        var resourceVersionStorageKeys = resourceVersionFindService.findStorageKeysByUserSeqList(userSeqList);
        var resourceStorageKeys = resourceQueryRepository.findStorageKeysByUserSeqList(userSeqList);
        List<ResourceStorageKeyData> result =
                new ArrayList<>(resourceVersionStorageKeys.size() + resourceStorageKeys.size());
        result.addAll(resourceVersionStorageKeys);
        result.addAll(resourceStorageKeys);
        return result;
    }

    @Override
    public ResourceUsageSummaryData findUsageSummaryByUserSeq(int userSeq) {
        return resourceQueryRepository.findUsageSummaryByUserSeq(userSeq);
    }
}
