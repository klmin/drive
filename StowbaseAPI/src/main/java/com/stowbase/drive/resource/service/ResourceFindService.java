package com.stowbase.drive.resource.service;

import com.stowbase.drive.partition.PartitionKey;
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
import com.stowbase.drive.resource.query.ResourceDeleteParentListQuery;
import com.stowbase.drive.resource.query.ResourceExistsQuery;
import com.stowbase.drive.resource.query.ResourceFindQuery;
import com.stowbase.drive.resource.query.ResourceHierarchyQuery;
import com.stowbase.drive.resource.query.ResourceListQuery;
import com.stowbase.drive.resource.query.ResourcePathQuery;
import java.util.List;

public interface ResourceFindService {

    List<ResourceData> findAll(ResourceListQuery query);

    void existsResourceName(ResourceExistsQuery query);

    ResourceExistsData findResourceByExists(ResourceExistsQuery query);
    /** 소유자 기준 단건 DTO(항상 DB 현재 값, 10-12 단계 4). 없으면 RESOURCE NOT_FOUND */
    ResourceDetailData findDetail(ResourceFindQuery query);
    /** 없으면 예외 대신 null을 반환한다. 조회 실패가 트랜잭션을 되돌려선 안 되는 경우(감사 로그 경로 조회 등)에 사용한다. */
    ResourceDetailData findDetailOrNull(ResourceFindQuery query);

    boolean existsByResource(ResourceFindQuery query);

    boolean existsByShareToken(String shareToken);

    ResourceTokenAccessData findResourceByShareToken(String shareToken, boolean isDelete);

    ResourceData findByIdAndIsDelete(ResourceFindQuery query);

    List<ResourceDeleteParentData> findAllByDeleteParentFolderSeq(ResourceDeleteParentListQuery query);

    List<ResourceHierarchyData> findResourceHierarchy(ResourceHierarchyQuery query);

    List<ResourceHierarchyData> findResourceHierarchyByPartitionKeys(List<PartitionKey> keys, Boolean isDelete);

    List<ResourceVersionHierarchyData> findResourceVersionsByFolderHierarchy(long resourceSeq, int userSeq);

    List<ResourceTreeData> findResourceTree(ResourceFindQuery query);

    List<ResourcePathData> findFolderAndDescendants(ResourcePathQuery query);

    List<ResourceStorageKeyData> findStorageKeysByUserSeqList(List<Integer> userSeqList);

    ResourceUsageSummaryData findUsageSummaryByUserSeq(int userSeq);
}
