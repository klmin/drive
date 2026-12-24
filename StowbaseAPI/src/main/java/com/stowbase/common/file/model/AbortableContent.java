package com.stowbase.common.file.model;

/** 다 읽지 않고 끊을 수 있는 본문 — 끊지 않고 닫으면 남은 본문을 끝까지 읽을 수 있다 */
public interface AbortableContent {

    void abort();
}
