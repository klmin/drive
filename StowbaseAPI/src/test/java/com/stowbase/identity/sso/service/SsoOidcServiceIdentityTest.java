package com.stowbase.identity.sso.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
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
import com.stowbase.identity.sso.handler.SsoAuthHandler;
import com.stowbase.identity.sso.handler.oidc.OidcBrowserBinding;
import com.stowbase.identity.sso.identity.service.UserSsoIdentityFindService;
import com.stowbase.identity.sso.identity.service.UserSsoIdentityService;
import com.stowbase.identity.sso.model.SsoUserInfo;
import com.stowbase.identity.sso.properties.SsoProperties;
import com.stowbase.identity.sso.provider.data.SsoProviderData;
import com.stowbase.identity.sso.provider.data.SsoProviderDetailData;
import com.stowbase.identity.sso.provider.enums.SsoProviderProtocolType;
import com.stowbase.identity.sso.provider.service.SsoProviderFindService;
import com.stowbase.identity.sso.registry.SsoHandlerRegistry;
import com.stowbase.identity.tenant.domain.ClientDomainService;
import com.stowbase.identity.user.audit.UserAuditLookupService;
import com.stowbase.identity.user.data.UserAuthData;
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

/** IdP 쪽 계정이 바뀌어(subject 변경) 들어온 사용자 — 저장 단계의 유니크 위반(500) 대신 SSO_019 로 거절하고 연결을 바꾸지 않는다. */
@ExtendWith(MockitoExtension.class)
@DisplayName("SsoOidcService — 이미 다른 subject 로 연결된 계정")
class SsoOidcServiceIdentityTest {

    private static final int TENANT = 10;
    private static final int PROVIDER = 2;
    private static final int USER = 6;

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

    @Mock
    SsoAuthHandler handler;

    private final OidcBrowserBinding binding = OidcBrowserBinding.create();

    @BeforeEach
    void setUp() {
        TenantContext.set(TENANT);
        when(jwtProvider.validateSsoState("state"))
                .thenReturn(new SsoStateClaims(PROVIDER, TENANT, binding.bindingHash()));
        SsoProviderData provider = SsoProviderData.builder()
                .ssoProviderSeq(PROVIDER)
                .tenantSeq(TENANT)
                .protocolType(SsoProviderProtocolType.OIDC)
                .build();
        when(ssoProviderFindService.findDetailById(PROVIDER))
                .thenReturn(SsoProviderDetailData.builder()
                        .ssoProviderData(provider)
                        .build());
        when(handlerRegistry.get(SsoProviderProtocolType.OIDC)).thenReturn(handler);
        when(handler.callbackPath()).thenReturn("/callback");
        when(clientDomainService.getDomainBackEnd(TENANT)).thenReturn("http://localhost:8080");
        when(handler.handleCallback(any(), any(), any()))
                .thenReturn(new SsoUserInfo("new-subject", "user@example.test", "User", true));
        // 새 subject 로는 연결이 없고, email 로는 같은 테넌트 활성 계정이 있다
        when(userSsoIdentityFindService.findWithUser(PROVIDER, TENANT, "new-subject"))
                .thenReturn(null);
        UserAuthData user = mock(UserAuthData.class);
        when(user.getUserSeq()).thenReturn(USER);
        when(userFindService.findActiveAuthInTenant("user@example.test", TENANT))
                .thenReturn(user);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    @DisplayName("이 Provider 에 이미(옛 subject 로) 연결돼 있으면 SSO_019, 새 연결을 저장하지 않는다")
    void alreadyLinkedWithOtherSubjectRejected() {
        when(userSsoIdentityFindService.isLinkedToProvider(USER, PROVIDER)).thenReturn(true);

        assertThatThrownBy(() -> service.handleCallback("code", "state", binding.secret()))
                .isInstanceOfSatisfying(
                        ApiRuntimeException.class,
                        e -> assertThat(e.getCode()).isEqualTo(SsoErrorCode.IDENTITY_SUBJECT_CHANGED));
        verify(userSsoIdentityService, never()).save(any());
    }

    @Test
    @DisplayName("연결이 없으면 기존대로 email 로 처음 연결한다")
    void notLinkedSavesNewIdentity() {
        when(userSsoIdentityFindService.isLinkedToProvider(USER, PROVIDER)).thenReturn(false);
        when(systemConfigFindService.findMfaStatusConfig(TENANT))
                .thenReturn(com.stowbase.platform.systemconfig.data.MfaStatusData.builder()
                        .enabled(false)
                        .build());
        when(jwtProvider.createSsoLoginToken(USER, TENANT, SsoProviderProtocolType.OIDC))
                .thenReturn("login-token");

        assertThat(service.handleCallback("code", "state", binding.secret()).token())
                .isEqualTo("login-token");
        verify(userSsoIdentityService).save(any());
    }
}
