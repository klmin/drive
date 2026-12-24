package com.stowbase.identity.adapter.in.web.admin.loginsetting.usecase;

import com.stowbase.audit.aspect.annotation.AuditLog;
import com.stowbase.common.exception.ApiRuntimeException;
import com.stowbase.common.security.TenantContext;
import com.stowbase.common.valid.StowbaseAssert;
import com.stowbase.identity.adapter.in.web.admin.loginsetting.converter.AdminLoginSettingConverter;
import com.stowbase.identity.adapter.in.web.admin.loginsetting.request.LoginSettingRequest;
import com.stowbase.identity.adapter.in.web.admin.loginsetting.request.LoginSettingSaveRequest;
import com.stowbase.identity.adapter.in.web.admin.loginsetting.response.LoginSettingResponse;
import com.stowbase.identity.sso.constants.SsoConstants;
import com.stowbase.identity.sso.protocol.exception.SsoProtocolErrorCode;
import com.stowbase.identity.sso.provider.exception.SsoProviderErrorCode;
import com.stowbase.identity.sso.provider.service.SsoProviderFindService;
import com.stowbase.identity.sso.provider.service.SsoProviderService;
import com.stowbase.identity.superadmin.loginsetting.service.SuperAdminLoginSettingFindService;
import com.stowbase.identity.tenant.domain.ClientDomainService;
import com.stowbase.identity.tenant.enums.LoginType;
import com.stowbase.identity.tenant.policy.TenantFeature;
import com.stowbase.identity.tenant.policy.TenantFeatureRequired;
import com.stowbase.identity.tenant.policy.TenantPolicy;
import com.stowbase.identity.tenant.service.TenantFindService;
import com.stowbase.identity.tenant.service.TenantService;
import com.stowbase.platform.systemconfig.audit.SettingAuditLookupService;
import com.stowbase.platform.systemconfig.audit.SettingAuditService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AdminLoginSettingUseCase {

    private final AdminLoginSettingConverter adminLoginSettingConverter;
    private final TenantFindService tenantFindService;
    private final TenantService tenantService;
    private final SsoProviderFindService ssoProviderFindService;
    private final ClientDomainService clientDomainService;
    private final SsoProviderService ssoProviderService;
    private final SuperAdminLoginSettingFindService superAdminLoginSettingFindService;
    private final SettingAuditLookupService settingAuditLookupService;
    private final SettingAuditService settingAuditService;
    private final TenantPolicy tenantPolicy;

    public LoginSettingResponse get(LoginSettingRequest request) {
        int tenantSeq = TenantContext.getOrThrow();
        var superSetting = superAdminLoginSettingFindService.find();
        // 로그인 판정(LoginConfigService)과 같은 기준 — SYSTEM_MANAGED 는 전체 적용을 무시하고 테넌트 설정을 보여 준다
        boolean enforced = superSetting != null
                && superSetting.isEnforced()
                && tenantPolicy.allows(tenantSeq, TenantFeature.LOGIN_SETTING);

        if (enforced) {

            LoginType loginType = superSetting.loginType();

            if (LoginType.LOCAL == loginType) {
                return new LoginSettingResponse(LoginType.LOCAL, null, true, List.of());
            }

            String redirectUri = LoginType.OIDC == loginType
                    ? clientDomainService.getDomainBackEnd(tenantSeq) + SsoConstants.Oidc.OIDC_CALLBACK_PATH
                    : null;
            var protocolType = adminLoginSettingConverter.toProtocolType(loginType);
            var configs = ssoProviderFindService.findAllGlobalDetailsByProtocol(protocolType).stream()
                    .map(adminLoginSettingConverter::toConfigResponse)
                    .toList();

            return new LoginSettingResponse(loginType, redirectUri, true, configs);
        }

        var tenant = tenantFindService.findByTenantSeq(tenantSeq);
        var requestLoginType = request.loginType();
        LoginType loginType = requestLoginType == null ? tenant.getLoginType() : requestLoginType;

        if (LoginType.LOCAL == loginType) {
            return new LoginSettingResponse(LoginType.LOCAL, null, false, List.of());
        }

        String redirectUri = LoginType.OIDC == loginType
                ? clientDomainService.getDomainBackEnd(tenantSeq) + SsoConstants.Oidc.OIDC_CALLBACK_PATH
                : null;
        var protocolType = adminLoginSettingConverter.toProtocolType(loginType);
        var configs =
                ssoProviderFindService.findAllDetailsByTenantAndProtocol(tenant.getTenantSeq(), protocolType).stream()
                        .map(adminLoginSettingConverter::toConfigResponse)
                        .toList();

        return new LoginSettingResponse(loginType, redirectUri, false, configs);
    }

    @AuditLog
    @Transactional
    @TenantFeatureRequired(TenantFeature.LOGIN_SETTING)
    public void save(LoginSettingSaveRequest request) {

        var superSetting = superAdminLoginSettingFindService.find();
        StowbaseAssert.throwIfTrue(
                superSetting != null && superSetting.isEnforced(), SsoProviderErrorCode.SUPER_ADMIN_LOGIN_ENFORCED);

        int tenantSeq = TenantContext.getOrThrow();
        var loginType = request.loginType();

        LoginType beforeLoginType = settingAuditLookupService.findTenantLoginType(tenantSeq);
        tenantService.updateLoginType(tenantSeq, loginType);
        settingAuditService.recordLoginMethodChangeIfNeeded(beforeLoginType, loginType);

        if (loginType == LoginType.LOCAL) {
            return;
        }

        var protocolType = adminLoginSettingConverter.toProtocolType(loginType);
        var upsertDtoList =
                adminLoginSettingConverter.toSsoProviderUpsertDtoList(request.providers(), protocolType, tenantSeq);

        switch (protocolType) {
            case JWT -> ssoProviderService.syncJwt(upsertDtoList.get(0));
            case OIDC -> ssoProviderService.syncOidcList(tenantSeq, upsertDtoList);
            default -> throw ApiRuntimeException.type(SsoProtocolErrorCode.UNSUPPORTED_PROTOCOL);
        }
    }
}
