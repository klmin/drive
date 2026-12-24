package com.stowbase.identity.quota.usage;

/** 사용자가 쓰고 있는 용량 — 파일을 가진 모듈이 구현한다 */
public interface UserStorageUsageFinder {

    UserStorageUsage findUsage(int userSeq);

    /** 올리는 중인 파일의 신고 크기 합계(확정 사용량과 별개) */
    long sumUploadingByte(int userSeq);
}
