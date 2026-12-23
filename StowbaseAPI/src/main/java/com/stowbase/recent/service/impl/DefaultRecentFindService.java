package com.stowbase.recent.service.impl;

import com.stowbase.permission.service.PermissionAggregationService;
import com.stowbase.recent.converter.RecentConverter;
import com.stowbase.recent.data.RecentResourceShareData;
import com.stowbase.recent.query.RecentListQuery;
import com.stowbase.recent.repository.RecentQueryRepository;
import com.stowbase.recent.service.RecentFindService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@RequiredArgsConstructor
@Service
@Transactional(readOnly = true)
public class DefaultRecentFindService implements RecentFindService {

    private final RecentQueryRepository recentQueryRepository;
    private final RecentConverter recentConverter;
    private final PermissionAggregationService permissionAggregationService;

    @Override
    public List<RecentResourceShareData> findAll(RecentListQuery query) {
        var recentList = recentQueryRepository.findAll(query);
        var userSeq = query.getUserSeq();
        return permissionAggregationService.mergeResourcesPermissionWithFarthest(
                userSeq, recentList, recentConverter::toRecentResourceShareData);
    }
}
