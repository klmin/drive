package com.stowbase.identity.sso.protocol.registry;

import com.stowbase.common.exception.ApiRuntimeException;
import com.stowbase.identity.sso.protocol.exception.SsoProtocolErrorCode;
import com.stowbase.identity.sso.protocol.service.SsoProtocolFindService;
import com.stowbase.identity.sso.protocol.service.SsoProtocolService;
import com.stowbase.identity.sso.provider.enums.SsoProviderProtocolType;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
public class SsoProtocolRegistry {

    private final Map<SsoProviderProtocolType, SsoProtocolService> services =
            new EnumMap<>(SsoProviderProtocolType.class);
    private final Map<SsoProviderProtocolType, SsoProtocolFindService> findServices =
            new EnumMap<>(SsoProviderProtocolType.class);

    public SsoProtocolRegistry(List<SsoProtocolService> serviceList, List<SsoProtocolFindService> findServiceList) {

        for (var service : serviceList) {
            var key = service.supports();
            var prev = services.putIfAbsent(key, service);
            if (prev != null) {
                throw new IllegalStateException("Duplicate Service for " + key);
            }
        }

        for (var findService : findServiceList) {
            var key = findService.supports();
            var prev = findServices.putIfAbsent(key, findService);
            if (prev != null) {
                throw new IllegalStateException("Duplicate FindService for " + key);
            }
        }
    }

    public SsoProtocolService get(SsoProviderProtocolType type) {
        SsoProtocolService service = services.get(type);
        if (service == null) {
            throw ApiRuntimeException.type(SsoProtocolErrorCode.UNSUPPORTED_PROTOCOL)
                    .with("protocolType", type);
        }
        return service;
    }

    public SsoProtocolFindService getFind(SsoProviderProtocolType type) {
        SsoProtocolFindService service = findServices.get(type);
        if (service == null) {
            throw ApiRuntimeException.type(SsoProtocolErrorCode.UNSUPPORTED_PROTOCOL)
                    .with("protocolType", type);
        }
        return service;
    }
}
