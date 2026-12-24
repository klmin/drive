package com.stowbase.drive.cleanup.trash.service;

import com.stowbase.common.StowbaseIntegrationTest;
import com.stowbase.identity.security.WithMockUserCustom;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

@StowbaseIntegrationTest
@Transactional
public class TrashCleanUpServiceTest {
    @Autowired
    private TrashCleanUpService trashCleanUpService;

    @WithMockUserCustom
    @Test
    public void cleanUpResourcesByDateTest() {
        trashCleanUpService.cleanUpResourcesByDate();
    }

    @WithMockUserCustom
    @Test
    public void cleanUpResourcesByUserTest() {
        Integer userSeq = 23;
        trashCleanUpService.cleanUpResourcesByUser(userSeq);
    }
}
