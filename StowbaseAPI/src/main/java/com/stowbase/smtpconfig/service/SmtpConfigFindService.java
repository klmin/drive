package com.stowbase.smtpconfig.service;

import com.stowbase.common.valid.StowbaseAssert;
import com.stowbase.smtpconfig.data.SmtpConfigData;
import com.stowbase.smtpconfig.exception.SmtpConfigErrorCode;
import com.stowbase.smtpconfig.repository.SmtpConfigQueryRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class SmtpConfigFindService {
    private final SmtpConfigQueryRepository smtpConfigQueryRepository;

    public SmtpConfigData findBySmtpConfigSeqDetail(Integer smtpConfigSeq, Integer tenantSeq) {
        var smtpConfig = smtpConfigQueryRepository.findBySmtpConfigSeq(smtpConfigSeq, tenantSeq);
        StowbaseAssert.throwIfNull(smtpConfig, SmtpConfigErrorCode.SMTP_CONFIG_NOT_FOUND);
        return smtpConfig;
    }

    public SmtpConfigData findCurrentSmtpConfig(Integer tenantSeq) {
        var smtpConfig = smtpConfigQueryRepository.findByTenant(tenantSeq);
        StowbaseAssert.throwIfNull(smtpConfig, SmtpConfigErrorCode.SMTP_CONFIG_NOT_FOUND);
        return smtpConfig;
    }
}
