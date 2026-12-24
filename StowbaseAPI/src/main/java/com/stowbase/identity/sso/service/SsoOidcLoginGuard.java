package com.stowbase.identity.sso.service;

import com.stowbase.common.exception.ApiRuntimeException;
import com.stowbase.identity.auth.service.LoginConfigService;
import com.stowbase.identity.security.TenantGuard;
import com.stowbase.identity.sso.exception.SsoErrorCode;
import com.stowbase.identity.sso.provider.data.SsoProviderData;
import com.stowbase.identity.sso.provider.enums.SsoProviderScope;
import com.stowbase.identity.sso.provider.enums.SsoProviderStatus;
import com.stowbase.identity.sso.provider.exception.SsoProviderErrorCode;
import com.stowbase.identity.tenant.enums.LoginType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 이 테넌트가 지금 이 provider 로 OIDC 로그인을 할 수 있는가 — 로그인 시작과 콜백에서 같은 기준으로 본다.
 * 콜백에서 다시 보지 않으면 관리자가 provider 를 끄거나 로그인 방식을 바꾼 뒤에도 state 수명(5분) 동안 시작해 둔 로그인이 끝까지 된다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SsoOidcLoginGuard {

    private final LoginConfigService loginConfigService;

    public void verify(int tenantSeq, SsoProviderData provider) {
        loginConfigService.validateLoginType(tenantSeq, LoginType.OIDC);

        // 범위·소유가 맞지 않으면 "없음" — 다른 테넌트의 provider 존재 여부를 흘리지 않는다
        boolean enforced = loginConfigService.isSuperAdminEnforced(tenantSeq);
        SsoProviderScope expectedScope = enforced ? SsoProviderScope.GLOBAL : SsoProviderScope.TENANT;
        if (provider.getScope() != expectedScope) {
            log.error(
                    "[SSO] scope 불일치. expected: {}, actual: {}, ssoProviderSeq: {}",
                    expectedScope,
                    provider.getScope(),
                    provider.getSsoProviderSeq());
            throw ApiRuntimeException.type(SsoProviderErrorCode.SSO_PROVIDER_NOT_FOUND);
        }
        if (provider.getScope() == SsoProviderScope.TENANT) {
            TenantGuard.verifyOwnership(provider.getTenantSeq(), SsoProviderErrorCode.SSO_PROVIDER_NOT_FOUND);
        }

        if (SsoProviderStatus.ACTIVE != provider.getStatus()) {
            throw ApiRuntimeException.type(SsoErrorCode.PROVIDER_DISABLED);
        }
    }
}
