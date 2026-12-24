package com.stowbase.identity.auth.publiclink;

import java.util.Optional;

/** 익명 로그인에 쓰는 공개 링크 확인 — 공유를 가진 모듈이 구현한다 */
public interface PublicLinkTenantFinder {

    /** 링크가 가리키는 파일·폴더의 테넌트. 링크가 없거나, 지워졌거나, 공개 링크 공유가 아니면 비어 있다 */
    Optional<Integer> findTenantSeq(String linkToken);
}
