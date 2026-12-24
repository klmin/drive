package com.stowbase.notification.data;

import com.stowbase.notification.event.enums.ActionType;
import com.stowbase.notification.resource.NotificationResource;
import java.time.Instant;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor // 공개 전체 생성자는 JPQL 생성자 식용(NotificationJpaRepository#findList)
public class NotificationData {
    private Long notificationSeq;
    private Integer sharedByUserSeq;
    private Long resourceSeq;
    private ActionType actionType;
    private String description;
    private Boolean isRead;
    private Integer registerUserSeq;
    private Instant registerDate;

    /** 리소스가 없는 알림(용량 경고 등)이면 null */
    public NotificationResource.Key resourceKey() {
        return sharedByUserSeq == null || resourceSeq == null
                ? null
                : new NotificationResource.Key(sharedByUserSeq, resourceSeq);
    }
}
