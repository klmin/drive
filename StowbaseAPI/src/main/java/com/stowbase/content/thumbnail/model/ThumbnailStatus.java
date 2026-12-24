package com.stowbase.content.thumbnail.model;

/** 썸네일 상태(tb_thumbnail.status). 행이 없으면 아직 요청 전 */
public enum ThumbnailStatus {
    PENDING,
    READY,
    /** 만들 수 없는 내용(손상·암호·상한 초과) — 다시 해도 같아 시도하지 않는다. 프로세스가 죽어 포기한 것만 하루 뒤 다시 해 본다 */
    UNAVAILABLE
}
