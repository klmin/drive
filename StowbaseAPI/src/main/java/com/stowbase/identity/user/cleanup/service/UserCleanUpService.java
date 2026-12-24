package com.stowbase.identity.user.cleanup.service;

import java.util.List;

public interface UserCleanUpService {

    void deleteUsersCascade(List<Integer> userList);
}
