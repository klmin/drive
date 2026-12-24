package com.stowbase.platform.license.repository;

/** SEAT 좌석 사용량 — 사용자를 아는 모듈이 구현한다 */
public interface SeatLicenseRepository {

    /** 테넌트의 ACTIVE 사용자 수. 표시용이고, 동시성 가드는 사용자 등록 쪽 조건부 INSERT 가 맡는다 */
    int countActiveUsers(int tenantSeq);
}
