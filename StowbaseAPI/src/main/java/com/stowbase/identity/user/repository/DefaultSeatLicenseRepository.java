package com.stowbase.identity.user.repository;

import com.stowbase.identity.user.enums.UserStatus;
import com.stowbase.platform.license.repository.SeatLicenseRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class DefaultSeatLicenseRepository implements SeatLicenseRepository {

    private final UserJpaRepository jpaRepository;

    @Override
    public int countActiveUsers(int tenantSeq) {
        return (int) jpaRepository.countByTenantSeqAndStatus(tenantSeq, UserStatus.ACTIVE);
    }
}
