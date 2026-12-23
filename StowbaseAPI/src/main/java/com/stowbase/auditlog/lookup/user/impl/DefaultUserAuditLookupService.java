package com.stowbase.auditlog.lookup.user.impl;

import com.stowbase.auditlog.lookup.user.UserAuditLookupService;
import com.stowbase.user.data.UserDetailData;
import com.stowbase.user.service.UserFindService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class DefaultUserAuditLookupService implements UserAuditLookupService {

    private final UserFindService userFindService;

    @Override
    public UserDetailData findUser(Integer userSeq) {
        return userFindService.findDetailByUserSeq(userSeq);
    }
}
