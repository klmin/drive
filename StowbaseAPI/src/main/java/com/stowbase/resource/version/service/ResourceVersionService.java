package com.stowbase.resource.version.service;

import com.stowbase.resource.version.dto.ResourceVersionSaveDto;
import com.stowbase.resource.version.result.ResourceVersionDeleteAllResult;
import com.stowbase.resource.version.result.ResourceVersionDeleteResult;
import com.stowbase.resource.version.result.ResourceVersionPushResult;
import com.stowbase.resource.version.result.ResourceVersionSaveResult;
import com.stowbase.resource.version.result.ResourceVersionStatsResult;

import java.util.Collection;
import java.util.List;

public interface ResourceVersionService {
    ResourceVersionPushResult pushCurrentAsVersion(ResourceVersionSaveDto current);
    void deleteByResource(Long resourceSeq, int userSeq);
    void deleteByResourceSeqList(List<Long> resourceSeqList, int userSeq);
    ResourceVersionDeleteResult deleteVersion(long resourceSeq, long resourceVersionSeq, int userSeq);
    ResourceVersionDeleteAllResult deleteAllVersions(long resourceSeq, int userSeq);
    ResourceVersionStatsResult calculateTotalVersionStats(long resourceSeq, int userSeq);
    void updateUserSeqForResource(long resourceSeq, int userSeq, int changeUserSeq);
    void updateUserSeqForResources(Collection<Long> resourceSeqList, int userSeq, int changeUserSeq);
    void deleteByUserSeqList(List<Integer> userSeqList);
}
