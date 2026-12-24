package com.stowbase.drive.starred.service.impl;

import com.stowbase.drive.permission.service.PermissionAggregationService;
import com.stowbase.drive.starred.converter.StarredConverter;
import com.stowbase.drive.starred.data.StarredResourceShareData;
import com.stowbase.drive.starred.query.StarredListQuery;
import com.stowbase.drive.starred.repository.StarredQueryRepository;
import com.stowbase.drive.starred.service.StarredFindService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class DefaultStarredFindService implements StarredFindService {

    private final StarredQueryRepository starredQueryRepository;
    private final StarredConverter starredConverter;
    private final PermissionAggregationService permissionAggregationService;

    @Override
    public List<StarredResourceShareData> findAll(StarredListQuery query) {
        var starredList = starredQueryRepository.findAll(query);
        var userSeq = query.getUserSeq();
        return permissionAggregationService.mergeResourcesPermissionWithFarthest(
                userSeq, starredList, starredConverter::toStarredResourceShareData);
    }
}
