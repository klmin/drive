package com.stowbase.drive.cleanup.storage.service;

import java.util.Collection;
import java.util.List;

/** 원본에서 만든 객체(썸네일 등) — 만든 모듈이 구현한다. 원본이 지워지면 함께 지운다 */
public interface DerivedObjects {

    /**
     * 원본의 파생 객체 기록을 지운다 — 부르는 쪽 트랜잭션에 합류한다.
     *
     * @return 스토리지에서 지울 파생 객체의 key. 파생 객체가 없던 원본은 빠진다
     */
    List<String> release(Collection<String> sourceKeys);
}
