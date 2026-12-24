package com.stowbase.identity.tenant.initialize;

import com.stowbase.identity.tenant.enums.TenantType;

/**
 * 테넌트를 만들 때 모듈이 가진 기본 설정을 저장한다. 테넌트 생성 트랜잭션 안에서 불리고, 예외를 던지면 생성 전체가 되돌아간다.
 * 모듈 사이 실행 순서는 정해 두지 않는다.
 */
public interface TenantDataInitializer {

    void initialize(int tenantSeq, TenantType tenantType);
}
