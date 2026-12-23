package com.stowbase.user.admin.service.impl;

import com.stowbase.user.admin.service.AdminUserFindService;
import com.stowbase.user.data.UserPendingDeleteData;
import com.stowbase.user.query.UserPendingDeleteListQuery;
import com.stowbase.user.query.UserPendingDeleteTargetQuery;
import com.stowbase.user.repository.UserQueryRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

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
