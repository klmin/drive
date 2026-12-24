package com.stowbase.identity.sso.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.stowbase.common.exception.ApiRuntimeException;
import com.stowbase.common.security.TenantContext;
import com.stowbase.identity.auth.audit.LoginAuditService;
import com.stowbase.identity.auth.model.SsoStateClaims;
import com.stowbase.identity.auth.service.AuthService;
import com.stowbase.identity.auth.utils.JwtProvider;
import com.stowbase.identity.mfa.service.MfaService;
import com.stowbase.identity.sso.converter.SsoConverter;
import com.stowbase.identity.sso.exception.SsoErrorCode;
import com.stowbase.identity.sso.handler.oidc.OidcBrowserBinding;
import com.stowbase.identity.sso.identity.service.UserSsoIdentityFindService;
import com.stowbase.identity.sso.identity.service.UserSsoIdentityService;
import com.stowbase.identity.sso.properties.SsoProperties;
import com.stowbase.identity.sso.provider.data.SsoProviderData;
import com.stowbase.identity.sso.provider.data.SsoProviderDetailData;
import com.stowbase.identity.sso.provider.enums.SsoProviderProtocolType;
import com.stowbase.identity.sso.provider.service.SsoProviderFindService;
import com.stowbase.identity.sso.registry.SsoHandlerRegistry;
import com.stowbase.identity.tenant.domain.ClientDomainService;
import com.stowbase.identity.user.audit.UserAuditLookupService;
import com.stowbase.identity.user.service.UserFindService;
import com.stowbase.platform.systemconfig.service.SystemConfigFindService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** 콜백의 브라우저 바인딩 — 로그인을 시작한 브라우저의 쿠키가 아니면 IdP 호출 전에 거절한다(로그인 CSRF). */
@ExtendWith(MockitoExtension.class)
@DisplayName("SsoOidcService — state 와 브라우저 쿠키 바인딩")
class SsoOidcServiceBindingTest {

    private static final int TENANT = 10;

    @Mock
    SsoConverter ssoConverter;

    @Mock
    SsoProviderFindService ssoProviderFindService;

    @Mock
    UserSsoIdentityFindService userSsoIdentityFindService;

    @Mock
    UserSsoIdentityService userSsoIdentityService;

    @Mock
    SsoHandlerRegistry handlerRegistry;

    @Mock
    JwtProvider jwtProvider;

    @Mock
    ClientDomainService clientDomainService;

    @Mock
    SystemConfigFindService systemConfigFindService;

    @Mock
    UserFindService userFindService;

    @Mock
    MfaService mfaService;

    @Mock
    SsoProperties ssoProperties;

    @Mock
    AuthService authService;

    @Mock
    UserAuditLookupService userAuditLookupService;

    @Mock
    LoginAuditService loginAuditService;

    @Mock
    SsoOidcLoginGuard ssoOidcLoginGuard;

    @InjectMocks
    SsoOidcService service;

    private final OidcBrowserBinding started = OidcBrowserBinding.create();

    @BeforeEach
    void setUp() {
        TenantContext.set(TENANT);
        when(jwtProvider.validateSsoState("state")).thenReturn(new SsoStateClaims(1, TENANT, started.bindingHash()));
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    @DisplayName("쿠키가 없으면(다른 브라우저로 콜백 링크를 연 경우) INVALID_STATE, provider 조회도 하지 않는다")
    void missingCookieRejected() {
        assertThatThrownBy(() -> service.handleCallback("code", "state", null))
                .isInstanceOfSatisfying(
                        ApiRuntimeException.class, e -> assertThat(e.getCode()).isEqualTo(SsoErrorCode.INVALID_STATE));
        verify(ssoProviderFindService, never()).findDetailById(anyInt());
    }

    @Test
    @DisplayName("다른 로그인의 쿠키 값이면 INVALID_STATE")
    void otherBrowserCookieRejected() {
        String attackerOwnLogin = OidcBrowserBinding.create().secret();

        assertThatThrownBy(() -> service.handleCallback("code", "state", attackerOwnLogin))
                .isInstanceOfSatisfying(
                        ApiRuntimeException.class, e -> assertThat(e.getCode()).isEqualTo(SsoErrorCode.INVALID_STATE));
        verify(ssoProviderFindService, never()).findDetailById(anyInt());
    }

    @Test
    @DisplayName("쿠키가 맞아도 로그인 시작 뒤 provider 가 꺼졌으면 IdP 를 부르기 전에 거절")
    void providerDisabledAfterStartRejected() {
        SsoProviderData provider = SsoProviderData.builder()
                .ssoProviderSeq(1)
                .tenantSeq(TENANT)
                .protocolType(SsoProviderProtocolType.OIDC)
                .build();
        when(ssoProviderFindService.findDetailById(1))
                .thenReturn(SsoProviderDetailData.builder()
                        .ssoProviderData(provider)
                        .build());
        doThrow(ApiRuntimeException.type(SsoErrorCode.PROVIDER_DISABLED))
                .when(ssoOidcLoginGuard)
                .verify(TENANT, provider);

        assertThatThrownBy(() -> service.handleCallback("code", "state", started.secret()))
                .isInstanceOfSatisfying(
                        ApiRuntimeException.class,
                        e -> assertThat(e.getCode()).isEqualTo(SsoErrorCode.PROVIDER_DISABLED));
        verify(handlerRegistry, never()).get(any());
    }
}
