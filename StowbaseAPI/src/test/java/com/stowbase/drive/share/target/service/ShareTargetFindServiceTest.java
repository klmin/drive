package com.stowbase.drive.share.target.service;

import com.stowbase.common.StowbaseIntegrationTest;
import com.stowbase.common.page.CursorType;
import com.stowbase.common.page.query.CursorPaginationQuery;
import com.stowbase.common.search.enums.SortOrder;
import com.stowbase.common.time.StowbaseTime;
import com.stowbase.drive.resource.enums.FileType;
import com.stowbase.drive.resource.enums.ResourceType;
import com.stowbase.drive.share.target.enums.ShareTargetSortField;
import com.stowbase.drive.share.target.query.ShareTargetListQuery;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

@StowbaseIntegrationTest
class ShareTargetFindServiceTest {

    @Autowired
    public ShareTargetFindService service;

    @Test
    void findAll() {

        Integer userSeq = 1;
        Boolean isDelete = false;
        ResourceType resourceType = null;
        FileType fileType = null;
        String userId = null;
        LocalDate startDate = null;
        LocalDate endDate = null;
        ShareTargetSortField sortBy = null;
        SortOrder sortOrder = null;
        Integer ps = 10;
        Long ci = null;
        Object cv = null; // sb 기준에 맞춰서 리소스 값 저장 ex) UPDATE -> LocalDate.of(2025, 6, 12)
        CursorType ct = null;
        CursorPaginationQuery page = CursorPaginationQuery.of(cv, ci, ct, ps);

        var query = ShareTargetListQuery.builder()
                .userSeq(userSeq)
                .isDelete(isDelete)
                .resourceType(resourceType)
                .fileType(fileType)
                .userId(userId)
                .from(StowbaseTime.startOfDay(startDate))
                .to(StowbaseTime.endExclusive(endDate))
                .sortBy(sortBy)
                .sortOrder(sortOrder)
                // .page(page)
                .build();

        service.findAll(query);
    }

    @Test
    void countAll() {}
}
