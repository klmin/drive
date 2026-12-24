package com.stowbase.notification.resource;

/** 알림·메일에 표시하는 파일·폴더 */
public record NotificationResource(Key key, NotificationResourceType type, String name, String ext) {

    /** 소유자가 바뀐 리소스는 이전 소유자의 알림에 표시하지 않으므로 소유자까지 같아야 한다 */
    public record Key(int ownerUserSeq, long resourceSeq) {}
}
