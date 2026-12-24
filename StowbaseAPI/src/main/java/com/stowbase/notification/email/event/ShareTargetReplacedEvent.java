package com.stowbase.notification.email.event;

import com.stowbase.notification.resource.NotificationResourceType;
import java.util.List;
import java.util.Locale;

/** 공유 대상이 추가돼 메일을 보내야 한다 — 공유한 트랜잭션 안에서 발행한다 */
public record ShareTargetReplacedEvent(
        Integer tenantSeq,
        String requestUserId,
        String requestUserName,
        NotificationResourceType resourceType,
        String resourceName,
        List<String> shareTargetUserEmails,
        Locale locale) {}
