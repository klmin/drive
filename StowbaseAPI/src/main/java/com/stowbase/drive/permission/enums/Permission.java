package com.stowbase.drive.permission.enums;

import java.util.Set;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;

@AllArgsConstructor(access = AccessLevel.PRIVATE)
@Getter
public enum Permission {
    VIEW(Set.of()),
    EDIT(Set.of(VIEW)),
    DOWNLOAD(Set.of(VIEW)),
    UPLOAD(Set.of(VIEW)),
    DELETE(Set.of(VIEW, EDIT, UPLOAD)),
    SHARE(Set.of(VIEW));

    private final Set<Permission> prerequisites;
}
