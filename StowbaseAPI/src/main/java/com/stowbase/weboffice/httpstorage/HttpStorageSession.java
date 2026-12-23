package com.stowbase.weboffice.httpstorage;

import com.stowbase.weboffice.enums.WebOfficeType;

public record HttpStorageSession(
        Integer tenantSeq,
        Integer userSeq,
        Integer ownerUserSeq,
        Long resourceSeq,
        String adapter,
        String path,
        WebOfficeType app,
        long expiresAt) {
    public String docId() {
        return ownerUserSeq + "-" + resourceSeq;
    }
}
