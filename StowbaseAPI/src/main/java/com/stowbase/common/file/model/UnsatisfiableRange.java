package com.stowbase.common.file.model;

/** 요청한 구간이 파일 밖이라 열지 못한 예외가 함께 알리는 실제 크기 */
public interface UnsatisfiableRange {

    long getSize();
}
