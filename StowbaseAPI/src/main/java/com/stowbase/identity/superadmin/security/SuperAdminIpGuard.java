package com.stowbase.identity.superadmin.security;

import com.stowbase.common.exception.ApiRuntimeException;
import com.stowbase.common.util.IpMatcherUtil;
import com.stowbase.common.util.LogSafe;
import com.stowbase.identity.access.exception.AccessErrorCode;
import com.stowbase.identity.superadmin.properties.SuperAdminIpProperty;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.web.util.matcher.IpAddressMatcher;
import org.springframework.stereotype.Component;

@Slf4j
@Component
public class SuperAdminIpGuard {

    private final List<IpAddressMatcher> matchers;

    public SuperAdminIpGuard(SuperAdminIpProperty property) {
        log.info("property.allowedIps() : {}", property.allowedIps());
        this.matchers = IpMatcherUtil.build(property.allowedIps());
    }

    public void checkAllowed(String clientIp) {
        if (matchers.isEmpty()) {
            return;
        }
        if (!IpMatcherUtil.matchAny(matchers, clientIp)) {
            log.error("[SuperAdminIpGuard] blocked clientIp: {}", LogSafe.of(clientIp));
            throw ApiRuntimeException.type(AccessErrorCode.BLOCKED_IP);
        }
    }
}
