package com.stowbase.identity.user.admin.service;

import com.stowbase.identity.user.data.UserPendingDeleteData;
import com.stowbase.identity.user.query.UserPendingDeleteListQuery;
import com.stowbase.identity.user.query.UserPendingDeleteTargetQuery;
import java.util.List;

public interface AdminUserFindService {

    List<UserPendingDeleteData> findPendingDeleteUsers(UserPendingDeleteListQuery query);

    List<UserPendingDeleteData> findPendingDeleteTargets(UserPendingDeleteTargetQuery query);
}
