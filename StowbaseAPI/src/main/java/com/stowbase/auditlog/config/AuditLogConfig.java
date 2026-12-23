package com.thinkfree.drive.auditlog.config;

import com.thinkfree.drive.auditlog.lookup.tenant.TenantNameResolver;
import com.thinkfree.drive.auditlog.sender.impl.AuditLogPayloadToEventInMapper;
import com.thinkfree.drive.userlog.service.IpLocationService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** 감사 이벤트의 변환 — Governance 로 보내든 DB 에 저장하든 같은 것을 쓴다 */
@Configuration(proxyBeanMethods = false)
public class AuditLogConfig {

    @Bean
    public AuditLogPayloadToEventInMapper auditLogPayloadToEventInMapper(
            GovernanceSdkProperties properties,
            TenantNameResolver tenantNameResolver,
            IpLocationService ipLocationService) {
        return new AuditLogPayloadToEventInMapper(
                properties.getOrigin().getInstanceId(), tenantNameResolver, ipLocationService);
    }
}
