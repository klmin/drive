package com.stowbase.common.page;

import com.fasterxml.jackson.annotation.JsonCreator;

/** 커서 값이 같을 때의 순서 — 폴더와 파일이 섞인 목록에서 마지막 항목이 어느 쪽이었는지. 한 종류만 있는 목록은 null */
public enum CursorType {
    FILE,
    FOLDER;

    @JsonCreator
    public static CursorType from(String value) {
        return value == null ? null : valueOf(value.toUpperCase());
    }
}
