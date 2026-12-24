package com.stowbase.platform.basedomain.address;

/** 베이스 도메인의 호스트로 받을 수 있는 값인지 — 테넌트 주소 방식(SUBDOMAIN·PATH)을 아는 모듈이 구현한다 */
public interface BaseDomainHostPolicy {

    /** @param host 스킴·포트를 뗀 호스트(모양 검사는 {@link BaseDomainAddress} 가 먼저 한다) */
    boolean isAcceptableBaseDomain(String host);
}
