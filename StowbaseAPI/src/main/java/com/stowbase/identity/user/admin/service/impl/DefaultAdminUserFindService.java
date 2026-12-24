package com.stowbase.identity.user.admin.service.impl;

import com.stowbase.identity.user.admin.service.AdminUserFindService;
import com.stowbase.identity.user.data.UserPendingDeleteData;
import com.stowbase.identity.user.query.UserPendingDeleteListQuery;
import com.stowbase.identity.user.query.UserPendingDeleteTargetQuery;
import com.stowbase.identity.user.repository.UserQueryRepository;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DefaultAdminUserFindService implements AdminUserFindService {

    private final UserQueryRepository userQueryRepository;

    @Override
    public List<UserPendingDeleteData> findPendingDeleteUsers(UserPendingDeleteListQuery query) {
        return userQueryRepository.findPendingDeleteUsers(query);
    }

    @Override
    public List<UserPendingDeleteData> findPendingDeleteTargets(UserPendingDeleteTargetQuery query) {
        return userQueryRepository.findPendingDeleteTargets(query);
    }
}
