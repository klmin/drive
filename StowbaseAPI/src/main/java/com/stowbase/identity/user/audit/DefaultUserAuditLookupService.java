package com.stowbase.identity.user.audit;

import com.stowbase.identity.user.data.UserDetailData;
import com.stowbase.identity.user.service.UserFindService;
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
