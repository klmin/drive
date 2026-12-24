package com.stowbase.notification.adapter.in.web.notification.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.stowbase.common.page.request.CursorPagingRequest;
import com.stowbase.notification.adapter.in.web.notification.converter.NotificationRequestConverter;
import com.stowbase.notification.adapter.in.web.notification.converter.NotificationResponseConverter;
import com.stowbase.notification.adapter.in.web.notification.request.NotificationListRequest;
import com.stowbase.notification.adapter.in.web.notification.response.NotificationListResponse;
import com.stowbase.notification.data.NotificationData;
import com.stowbase.notification.event.enums.ActionType;
import com.stowbase.notification.resource.NotificationResource;
import com.stowbase.notification.resource.NotificationResource.Key;
import com.stowbase.notification.resource.NotificationResourceFinder;
import com.stowbase.notification.resource.NotificationResourceType;
import com.stowbase.notification.service.NotificationFindService;
import com.stowbase.notification.service.NotificationService;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

@DisplayName("알림 목록 — 파일·폴더 정보를 한 번에 붙인다")
class NotificationUseCaseListTest {

    private static final int USER_SEQ = 7;
    private static final Key FILE = new Key(1, 100);
    private static final Key DELETED = new Key(2, 200);

    private final NotificationFindService findService = mock(NotificationFindService.class);
    private final NotificationResourceFinder resourceFinder = mock(NotificationResourceFinder.class);
    private final NotificationUseCase useCase = new NotificationUseCase(
            Mappers.getMapper(NotificationRequestConverter.class),
            Mappers.getMapper(NotificationResponseConverter.class),
            findService,
            mock(NotificationService.class),
            resourceFinder);

    @Test
    void 리소스가_없거나_지워진_알림도_순서대로_나온다() {
        given(findService.findAll(any()))
                .willReturn(List.of(
                        notification(4, FILE.ownerUserSeq(), FILE.resourceSeq()),
                        notification(3, FILE.ownerUserSeq(), FILE.resourceSeq()),
                        notification(2, DELETED.ownerUserSeq(), DELETED.resourceSeq()),
                        notification(1, 1, null)));
        given(resourceFinder.findAll(Set.of(FILE, DELETED)))
                .willReturn(List.of(new NotificationResource(FILE, NotificationResourceType.FILE, "a.txt", "txt")));

        var response = useCase.findAllCursorPaginated(
                new NotificationListRequest(null), new CursorPagingRequest(null, null, null, 10), USER_SEQ);

        assertThat(response.getList())
                .extracting(
                        NotificationListResponse::notificationSeq,
                        NotificationListResponse::resourceSeq,
                        NotificationListResponse::resourceType,
                        NotificationListResponse::resourceName,
                        NotificationListResponse::ext)
                .containsExactly(
                        tuple(4L, 100L, NotificationResourceType.FILE, "a.txt", "txt"),
                        tuple(3L, 100L, NotificationResourceType.FILE, "a.txt", "txt"),
                        tuple(2L, 200L, null, null, null),
                        tuple(1L, null, null, null, null));
        verify(resourceFinder).findAll(any());
    }

    private static NotificationData notification(long seq, Integer sharedBy, Long resourceSeq) {
        return NotificationData.builder()
                .notificationSeq(seq)
                .sharedByUserSeq(sharedBy)
                .resourceSeq(resourceSeq)
                .actionType(ActionType.SHARED)
                .description("{}")
                .isRead(false)
                .registerUserSeq(1)
                .build();
    }
}
