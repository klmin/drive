package com.stowbase.common.search;

import static org.assertj.core.api.Assertions.assertThat;

import com.stowbase.common.search.enums.SortOrder;
import com.stowbase.drive.application.resource.command.ResourceSearchCommand;
import com.stowbase.drive.application.share.command.SharedListCommand;
import com.stowbase.drive.application.starred.command.StarredListCommand;
import com.stowbase.drive.application.trash.command.TrashListCommand;
import com.stowbase.drive.resource.data.ResourceData;
import com.stowbase.drive.resource.enums.ResourceSortField;
import com.stowbase.drive.resource.enums.ResourceType;
import com.stowbase.drive.share.target.enums.ShareTargetSortField;
import com.stowbase.drive.starred.enums.StarredSortField;
import com.stowbase.drive.trash.enums.TrashSortField;
import org.junit.jupiter.api.Test;

/** 목록 커서가 끝나지 않던 두 경우의 회귀 — SIZE 정렬의 폴더 커서 값, 정렬 방향 누락. */
class CursorSortDefaultsTest {

    @Test
    void sizeCursorValueOfFolderIsZero() {
        ResourceData folder =
                ResourceData.builder().resourceType(ResourceType.FOLDER).build();
        ResourceData file = ResourceData.builder()
                .resourceType(ResourceType.FILE)
                .sizeByte(42L)
                .build();

        assertThat(ResourceSortField.SIZE.getExtractor().apply(folder)).isEqualTo(0L);
        assertThat(StarredSortField.SIZE.getExtractor().apply(folder)).isEqualTo(0L);
        assertThat(ShareTargetSortField.SIZE.getExtractor().apply(folder)).isEqualTo(0L);
        assertThat(TrashSortField.SIZE.getExtractor().apply(folder)).isEqualTo(0L);
        assertThat(ResourceSortField.SIZE.getExtractor().apply(file)).isEqualTo(42L);
    }

    @Test
    void sortOrderDefaultsToAscOnlyWhenSortByGiven() {
        assertThat(ResourceSearchCommand.builder()
                        .sortBy(ResourceSortField.SIZE)
                        .build()
                        .sortOrder())
                .isEqualTo(SortOrder.ASC);
        assertThat(SharedListCommand.builder()
                        .sortBy(ShareTargetSortField.SHARE)
                        .build()
                        .sortOrder())
                .isEqualTo(SortOrder.ASC);
        assertThat(StarredListCommand.builder()
                        .sortBy(StarredSortField.UPDATE)
                        .build()
                        .sortOrder())
                .isEqualTo(SortOrder.ASC);
        assertThat(TrashListCommand.builder()
                        .sortBy(TrashSortField.SIZE)
                        .build()
                        .sortOrder())
                .isEqualTo(SortOrder.ASC);

        assertThat(ResourceSearchCommand.builder()
                        .sortBy(ResourceSortField.NAME)
                        .sortOrder(SortOrder.DESC)
                        .build()
                        .sortOrder())
                .isEqualTo(SortOrder.DESC);
        assertThat(ResourceSearchCommand.builder().build().sortOrder()).isNull();
        assertThat(TrashListCommand.builder().sortOrder(SortOrder.DESC).build().sortBy())
                .isNull();
    }
}
