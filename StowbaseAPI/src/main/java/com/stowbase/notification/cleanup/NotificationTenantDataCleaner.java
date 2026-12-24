package com.stowbase.notification.cleanup;

import com.stowbase.identity.tenant.cleanup.TenantDataCleaner;
import com.stowbase.notification.smtpconfig.service.SmtpConfigService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class NotificationTenantDataCleaner implements TenantDataCleaner {

    private final SmtpConfigService smtpConfigService;

    @Override
    public void deleteByTenant(int tenantSeq) {
        smtpConfigService.deleteByTenant(tenantSeq);
    }
}
