package com.stowbase.identity.sso.identity.service;

import com.stowbase.identity.sso.identity.data.UserSsoIdentityData;

public interface UserSsoIdentityFindService {

    /** 같은 Provider·테넌트·subject 의 연결 — GLOBAL Provider 는 테넌트마다 연결이 따로라 테넌트로 좁힌다 */
    UserSsoIdentityData findWithUser(int ssoProviderSeq, int tenantSeq, String subject);

    /**
     * 이 사용자가 이 Provider 에 이미(다른 subject 로라도) 연결돼 있는지.
     * email 로 처음 연결하기 전에 본다 — 연결이 있는데 subject 가 다르면 IdP 쪽 계정이 바뀐 것이다
     */
    boolean isLinkedToProvider(int userSeq, int ssoProviderSeq);
}
