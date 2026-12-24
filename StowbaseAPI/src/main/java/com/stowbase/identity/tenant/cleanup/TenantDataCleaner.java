package com.stowbase.identity.tenant.cleanup;

/** 테넌트 삭제 때 모듈이 가진 테넌트 범위 데이터를 지운다. 삭제 트랜잭션 안에서 불린다(모듈 사이 실행 순서는 정해 두지 않는다) */
public interface TenantDataCleaner {

    void deleteByTenant(int tenantSeq);
}
