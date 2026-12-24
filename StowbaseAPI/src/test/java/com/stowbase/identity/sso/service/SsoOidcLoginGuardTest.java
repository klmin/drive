package com.stowbase.identity.sso.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;

import com.stowbase.common.exception.ApiRuntimeException;
import com.stowbase.common.security.TenantContext;
import com.stowbase.identity.auth.exception.AuthErrorCode;
import com.stowbase.identity.auth.service.LoginConfigService;
import com.stowbase.identity.sso.exception.SsoErrorCode;
import com.stowbase.identity.sso.provider.data.SsoProviderData;
import com.stowbase.identity.sso.provider.enums.SsoProviderProtocolType;
import com.stowbase.identity.sso.provider.enums.SsoProviderScope;
import com.stowbase.identity.sso.provider.enums.SsoProviderStatus;
import com.stowbase.identity.sso.provider.exception.SsoProviderErrorCode;
import com.stowbase.identity.tenant.enums.LoginType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** 로그인 시작과 콜백이 같이 쓰는 검사 — 콜백에서 다시 보므로, 시작 뒤에 provider 를 끄면 state 수명 안이라도 로그인이 끝나지 않는다. */
@ExtendWith(MockitoExtension.class)
@DisplayName("SsoOidcLoginGuard — provider 사용 가능 여부")
class SsoOidcLoginGuardTest {

    private static final int TENANT = 10;
    private static final int OTHER_TENANT = 20;

    @Mock
    LoginConfigService loginConfigService;

    @InjectMocks
    SsoOidcLoginGuard guard;

    @BeforeEach
    void setUp() {
        TenantContext.set(TENANT);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    private static SsoProviderData provider(SsoProviderScope scope, int tenantSeq, SsoProviderStatus status) {
        return SsoProviderData.builder()
                .ssoProviderSeq(1)
                .tenantSeq(tenantSeq)
                .scope(scope)
                .status(status)
                .protocolType(SsoProviderProtocolType.OIDC)
                .build();
    }

    @Test
    @DisplayName("자기 테넌트의 활성 TENANT provider 는 통과")
    void activeOwnProviderPasses() {
        when(loginConfigService.isSuperAdminEnforced(TENANT)).thenReturn(false);

        assertThatCode(() -> guard.verify(TENANT, provider(SsoProviderScope.TENANT, TENANT, SsoProviderStatus.ACTIVE)))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("비활성 provider 는 PROVIDER_DISABLED")
    void inactiveProviderRejected() {
        when(loginConfigService.isSuperAdminEnforced(TENANT)).thenReturn(false);

        assertThatThrownBy(() ->
                        guard.verify(TENANT, provider(SsoProviderScope.TENANT, TENANT, SsoProviderStatus.INACTIVE)))
                .isInstanceOfSatisfying(
                        ApiRuntimeException.class,
                        e -> assertThat(e.getCode()).isEqualTo(SsoErrorCode.PROVIDER_DISABLED));
    }

    @Test
    @DisplayName("다른 테넌트의 provider 는 없는 것으로")
    void otherTenantProviderNotFound() {
        when(loginConfigService.isSuperAdminEnforced(TENANT)).thenReturn(false);

        assertThatThrownBy(() ->
                        guard.verify(TENANT, provider(SsoProviderScope.TENANT, OTHER_TENANT, SsoProviderStatus.ACTIVE)))
                .isInstanceOfSatisfying(
                        ApiRuntimeException.class,
                        e -> assertThat(e.getCode()).isEqualTo(SsoProviderErrorCode.SSO_PROVIDER_NOT_FOUND));
    }

    @Test
    @DisplayName("전체 강제로 바뀐 뒤의 TENANT provider 는 없는 것으로")
    void tenantProviderUnderEnforcementNotFound() {
        when(loginConfigService.isSuperAdminEnforced(TENANT)).thenReturn(true);

        assertThatThrownBy(
                        () -> guard.verify(TENANT, provider(SsoProviderScope.TENANT, TENANT, SsoProviderStatus.ACTIVE)))
                .isInstanceOfSatisfying(
                        ApiRuntimeException.class,
                        e -> assertThat(e.getCode()).isEqualTo(SsoProviderErrorCode.SSO_PROVIDER_NOT_FOUND));
    }

    @Test
    @DisplayName("로그인 방식이 OIDC 가 아니게 바뀌면 그 오류가 그대로 나간다")
    void loginTypeChangedRejected() {
        ApiRuntimeException mismatch = ApiRuntimeException.type(AuthErrorCode.LOGIN_TYPE_MISMATCH);
        doThrow(mismatch).when(loginConfigService).validateLoginType(TENANT, LoginType.OIDC);

        assertThatThrownBy(
                        () -> guard.verify(TENANT, provider(SsoProviderScope.TENANT, TENANT, SsoProviderStatus.ACTIVE)))
                .isSameAs(mismatch);
    }
}
