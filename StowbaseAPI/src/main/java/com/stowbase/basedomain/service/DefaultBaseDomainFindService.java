package com.stowbase.basedomain.service;

import com.stowbase.basedomain.data.BaseDomainData;
import com.stowbase.basedomain.exception.BaseDomainErrorCode;
import com.stowbase.basedomain.repository.BaseDomainQueryRepository;
import com.stowbase.common.valid.StowbaseAssert;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DefaultBaseDomainFindService implements BaseDomainFindService {

    private final BaseDomainQueryRepository baseDomainQueryRepository;

    @Override
    public BaseDomainData findCurrent() {
        return baseDomainQueryRepository.findCurrent();
    }

    @Override
    public BaseDomainData findCurrentOrThrow() {
        BaseDomainData current = baseDomainQueryRepository.findCurrent();
        StowbaseAssert.throwIfNull(current, BaseDomainErrorCode.BASE_DOMAIN_NOT_FOUND);
        return current;
    }

    @Override
    public BaseDomainData findByBaseDomainSeqOrThrow(Integer baseDomainSeq) {
        BaseDomainData base = baseDomainQueryRepository.findByBaseDomainSeq(baseDomainSeq);
        StowbaseAssert.throwIfNull(base, BaseDomainErrorCode.BASE_DOMAIN_NOT_FOUND);
        return base;
    }
}
