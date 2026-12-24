package com.stowbase.drive.resource.enums;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.stowbase.common.page.CursorType;
import com.stowbase.notification.resource.NotificationResourceType;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public enum ResourceType {
    FILE,
    FOLDER;

    public CursorType toCursorType() {
        return isFile() ? CursorType.FILE : CursorType.FOLDER;
    }

    public NotificationResourceType toNotificationType() {
        return isFile() ? NotificationResourceType.FILE : NotificationResourceType.FOLDER;
    }

    public boolean isFile() {
        return ResourceType.FILE == this;
    }

    @JsonCreator
    public static ResourceType from(String value) {
        return value == null ? null : valueOf(value.toUpperCase());
    }
}
