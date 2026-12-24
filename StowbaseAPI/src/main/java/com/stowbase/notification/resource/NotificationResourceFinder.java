package com.stowbase.notification.resource;

import java.util.Collection;
import java.util.List;

/** 알림 목록에 표시할 파일·폴더 조회 — 리소스를 가진 모듈이 구현한다 */
public interface NotificationResourceFinder {

    /** 목록 한 번에 한 번만 부른다. 없는 리소스는 결과에서 빠진다 */
    List<NotificationResource> findAll(Collection<NotificationResource.Key> keys);
}
