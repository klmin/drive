package com.stowbase.user.admin.service;

import com.stowbase.user.data.UserPendingDeleteData;
import com.stowbase.user.query.UserPendingDeleteListQuery;
import com.stowbase.user.query.UserPendingDeleteTargetQuery;

import java.util.List;

public interface AdminUserFindService {
    
    List<UserPendingDeleteData> findPendingDeleteUsers(UserPendingDeleteListQuery query);
    List<UserPendingDeleteData> findPendingDeleteTargets(UserPendingDeleteTargetQuery query);
}
