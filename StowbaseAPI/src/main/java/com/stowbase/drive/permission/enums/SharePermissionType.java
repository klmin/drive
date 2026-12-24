package com.stowbase.drive.permission.enums;

import com.stowbase.drive.permission.support.PermissionHolder;
import java.util.function.Function;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;

@AllArgsConstructor(access = AccessLevel.PRIVATE)
public enum SharePermissionType {
    VIEW(PermissionHolder::getCanView),
    EDIT(PermissionHolder::getCanEdit),
    DOWNLOAD(PermissionHolder::getCanDownload),
    UPLOAD(PermissionHolder::getCanUpload),
    DELETE(PermissionHolder::getCanDelete),
    SHARE(PermissionHolder::getCanShare);

    private final Function<PermissionHolder, Boolean> checker;

    public boolean has(PermissionHolder permission) {
        return checker.apply(permission);
    }
}
