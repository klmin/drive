package com.stowbase.drive.resource.version.enums;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public enum ResourceVersionStatus {
    PENDING,
    DELETE,
    SUCCESS;
}
