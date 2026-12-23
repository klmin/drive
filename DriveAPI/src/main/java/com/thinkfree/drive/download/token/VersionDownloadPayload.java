package com.thinkfree.drive.download.token;

/** @param ipExempt 접속 IP 제한을 받지 않는 요청(API Key — 서버 간 호출)이 발급한 링크. 이 값이 없던 토큰은 null */
public record VersionDownloadPayload(
        Long resourceSeq,
        Long resourceVersionSeq,
        Integer sharedByUserSeq,
        Integer requestUserSeq,
        long expiresAt,
        Boolean ipExempt) {}
