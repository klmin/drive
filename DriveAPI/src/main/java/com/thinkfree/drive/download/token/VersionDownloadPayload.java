package com.thinkfree.drive.download.token;

import com.thinkfree.drive.apikey.data.ApiKeyRef;

/** @param apiKey 링크를 발급한 API Key. 로그인 사용자가 발급했으면 null */
public record VersionDownloadPayload(
        Long resourceSeq,
        Long resourceVersionSeq,
        Integer sharedByUserSeq,
        Integer requestUserSeq,
        long expiresAt,
        ApiKeyRef apiKey) {}
