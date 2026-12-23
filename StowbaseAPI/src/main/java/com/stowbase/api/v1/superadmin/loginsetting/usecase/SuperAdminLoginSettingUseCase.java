package com.stowbase.api.v1.superadmin.loginsetting.usecase;

import com.stowbase.api.v1.auth.enums.LoginType;
import com.stowbase.api.v1.superadmin.loginsetting.converter.SuperAdminLoginSettingRequestConverter;
import com.stowbase.api.v1.superadmin.loginsetting.request.SuperAdminLoginSettingRequest;
import com.stowbase.api.v1.superadmin.loginsetting.request.SuperAdminLoginSettingSaveRequest;
import com.stowbase.api.v1.superadmin.loginsetting.response.SuperAdminLoginSettingResponse;
import com.stowbase.auditlog.aspect.annotation.AuditLog;
import com.stowbase.auditlog.lookup.setting.SettingAuditLookupService;
import com.stowbase.auditlog.service.SettingAuditService;
import com.stowbase.global.exception.ApiRuntimeException;
import com.stowbase.sso.protocol.exception.SsoProtocolErrorCode;
import com.stowbase.sso.provider.enums.SsoProviderScope;
import com.stowbase.sso.provider.service.SsoProviderFindService;
import com.stowbase.sso.provider.service.SsoProviderService;
import com.stowbase.superadmin.loginsetting.data.SuperAdminLoginSettingData;
import com.stowbase.superadmin.loginsetting.service.SuperAdminLoginSettingFindService;
import com.stowbase.superadmin.loginsetting.service.SuperAdminLoginSettingService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class SuperAdminLoginSettingUseCase {

    private final SuperAdminLoginSettingRequestConverter superAdminLoginSettingRequestConverter;
    private final SuperAdminLoginSettingFindService superAdminLoginSettingFindService;
    private final SuperAdminLoginSettingService superAdminLoginSettingService;
    private final SsoProviderFindService ssoProviderFindService;
    private final SsoProviderService ssoProviderService;
    private final SettingAuditLookupService settingAuditLookupService;
    private final SettingAuditService settingAuditService;

    public SuperAdminLoginSettingResponse get(SuperAdminLoginSettingRequest request) {
        
        SuperAdminLoginSettingData setting = superAdminLoginSettingFindService.find();
        
        if (setting == null) {
            return new SuperAdminLoginSettingResponse(null, null, null, List.of());
        }
        
        Boolean isEnforced = setting.isEnforced();
        
        SsoProviderScope scope;
        
        if (request.s() != null) {
            scope = request.s();
        } else if (request.l() != null) {
            scope = SsoProviderScope.GLOBAL;
        } else {
            scope = isEnforced ? SsoProviderScope.GLOBAL : SsoProviderScope.TENANT;
        }
        LoginType loginType = request.l() == null ? setting.loginType() : request.l();
        Integer superAdminLoginSettingSeq = setting.superAdminLoginSettingSeq();
        
        if (scope == SsoProviderScope.TENANT) {
            return new SuperAdminLoginSettingResponse(superAdminLoginSettingSeq, null, false, List.of());
        }
        
        if (loginType == null || loginType == LoginType.LOCAL) {
            return new SuperAdminLoginSettingResponse(superAdminLoginSettingSeq, loginType, isEnforced, List.of());
        }

        var protocolType = superAdminLoginSettingRequestConverter.toProtocolType(loginType);
        var configs = ssoProviderFindService.findAllGlobalDetailsByProtocol(protocolType)
                                            .stream()
                                            .map(superAdminLoginSettingRequestConverter::toConfigResponse)
                                            .toList();

        if (configs.isEmpty()) {
            return new SuperAdminLoginSettingResponse(superAdminLoginSettingSeq, loginType, isEnforced, List.of());
        }

        return new SuperAdminLoginSettingResponse(superAdminLoginSettingSeq, loginType, isEnforced, configs);
    }

    @AuditLog
    @Transactional
    public void upsert(SuperAdminLoginSettingSaveRequest request) {

        boolean oldEnforced = settingAuditLookupService.isGlobalLoginEnforced();
        boolean newEnforced = Boolean.TRUE.equals(request.ie());

        if (!newEnforced) {
            superAdminLoginSettingService.upsertEnforce(request.ie());
            settingAuditService.recordGlobalLoginPolicyChangeIfNeeded(oldEnforced, newEnforced);
            return;
        }

        var loginType = request.l();
        var superAdminLoginSettingUpsertDto = superAdminLoginSettingRequestConverter.toEnforcedUpsertDto(request);

        superAdminLoginSettingService.upsert(superAdminLoginSettingUpsertDto);
        settingAuditService.recordGlobalLoginPolicyChangeIfNeeded(oldEnforced, newEnforced);

        if (loginType == LoginType.LOCAL) {
            return;
        }

        var protocolType = superAdminLoginSettingRequestConverter.toProtocolType(loginType);
        var upsertDtoList = superAdminLoginSettingRequestConverter.toSsoProviderUpsertDtoList(request.ps(), protocolType);

        switch (protocolType) {
            case JWT  -> ssoProviderService.syncGlobalJwt(upsertDtoList.get(0));
            case OIDC -> ssoProviderService.syncGlobalOidcList(upsertDtoList);
            default   -> throw ApiRuntimeException.type(SsoProtocolErrorCode.UNSUPPORTED_PROTOCOL);
        }
    }
}
