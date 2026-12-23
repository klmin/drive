package com.stowbase.sso.identity.service;

import com.stowbase.sso.identity.dto.UserSsoIdentitySaveDto;
import java.time.Instant;
import java.util.List;

public interface UserSsoIdentityService {

    void save(UserSsoIdentitySaveDto dto);

    void updateLastCallbackAt(long ssoUserIdentitySeq, Instant lastCallbackAt);

    void deleteByUsers(List<Integer> userSeqList);
}
