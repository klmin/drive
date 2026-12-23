package com.stowbase.cleanup.user.service;

import java.util.List;

public interface UserCleanUpService {
    
    void deleteUsersCascade(List<Integer> userList);
}
