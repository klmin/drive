package com.thinkfree.drive.storage.exception;

import lombok.Getter;

/** 요청한 구간이 파일 밖(416) — 응답의 {@code Content-Range} 에 실제 크기를 알려 준다 */
@Getter
public class RangeNotSatisfiableException extends StorageException {

    private final long size;

    public RangeNotSatisfiableException(long size) {
        super(StorageErrorCode.RANGE_NOT_SATISFIABLE);
        this.size = size;
    }
}
