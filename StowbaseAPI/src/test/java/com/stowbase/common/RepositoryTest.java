package com.stowbase.common;

import com.stowbase.identity.user.repository.UserQueryRepository;
import com.stowbase.identity.user.repository.UserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

@StowbaseIntegrationTest
@Transactional
public class RepositoryTest {

    @Autowired
    protected UserRepository userRepository;

    @Autowired
    protected UserQueryRepository userQueryRepository;
}
