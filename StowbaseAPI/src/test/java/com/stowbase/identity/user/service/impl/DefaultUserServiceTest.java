package com.stowbase.identity.user.service.impl;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.stowbase.common.StowbaseFixtures;
import com.stowbase.common.StowbaseIntegrationTest;
import com.stowbase.identity.user.enums.RoleType;
import com.stowbase.identity.user.role.service.UserRoleFindService;
import com.stowbase.identity.user.service.UserService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

@StowbaseIntegrationTest
class DefaultUserServiceTest {

    @Autowired
    public UserService userService;

    @Autowired
    public UserRoleFindService userRoleFindService;

    @Test
    void isAnonymousUser_anonymous() {
        // V1 시드 익명 사용자(tb_user_role = ANONYMOUS)
        assertTrue(userRoleFindService.holds(StowbaseFixtures.ANONYMOUS, RoleType.ANONYMOUS));
    }

    @Test
    void isAnonymousUser_loginUser() {
        // V1 시드 로그인 사용자(admin, ADMIN)
        assertFalse(userRoleFindService.holds(StowbaseFixtures.ADMIN, RoleType.ANONYMOUS));
        assertTrue(userRoleFindService.holds(StowbaseFixtures.ADMIN, RoleType.ADMIN));
    }
}
