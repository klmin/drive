package com.stowbase.identity.adapter.in.web.admin.loginsetting.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

import com.stowbase.common.security.TenantContext;
import com.stowbase.identity.adapter.in.web.admin.loginsetting.converter.AdminLoginSettingConverter;
import com.stowbase.identity.adapter.in.web.admin.loginsetting.request.LoginSettingRequest;
import com.stowbase.identity.sso.provider.service.SsoProviderFindService;
import com.stowbase.identity.sso.provider.service.SsoProviderService;
import com.stowbase.identity.superadmin.loginsetting.data.SuperAdminLoginSettingData;
import com.stowbase.identity.superadmin.loginsetting.service.SuperAdminLoginSettingFindService;
import com.stowbase.identity.tenant.data.TenantData;
import com.stowbase.identity.tenant.domain.ClientDomainService;
import com.stowbase.identity.tenant.enums.LoginType;
import com.stowbase.identity.tenant.policy.TenantFeature;
import com.stowbase.identity.tenant.policy.TenantPolicy;
import com.stowbase.identity.tenant.service.TenantFindService;
import com.stowbase.identity.tenant.service.TenantService;
import com.stowbase.platform.systemconfig.audit.SettingAuditLookupService;
import com.stowbase.platform.systemconfig.audit.SettingAuditService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** 관리자 로그인 설정 조회 — 슈퍼관리자 전체 적용 여부는 로그인 판정(LoginConfigService)과 같은 기준(SYSTEM_MANAGED 는 무시) */
@ExtendWith(MockitoExtension.class)
@DisplayName("AdminLoginSettingUseCase.get — 슈퍼관리자 전체 적용 판정")
class AdminLoginSettingUseCaseEnforceTest {

    private static final int TENANT = 7;

    @Mock
    private AdminLoginSettingConverter adminLoginSettingConverter;

    @Mock
    private TenantFindService tenantFindService;

    @Mock
    private TenantService tenantService;

    @Mock
    private SsoProviderFindService ssoProviderFindService;

    @Mock
    private ClientDomainService clientDomainService;

    @Mock
    private SsoProviderService ssoProviderService;

    @Mock
    private SuperAdminLoginSettingFindService superAdminLoginSettingFindService;

    @Mock
    private SettingAuditLookupService settingAuditLookupService;

    @Mock
    private SettingAuditService settingAuditService;

    @Mock
    private TenantPolicy tenantPolicy;

    @InjectMocks
    private AdminLoginSettingUseCase adminLoginSettingUseCase;

    @AfterEach
    void clear() {
        TenantContext.clear();
    }

    private static SuperAdminLoginSettingData enforced(LoginType loginType) {
        Integer seq = 1; // 박싱 없이 원시 boolean 정식 생성자를 고르게 한다(보조 생성자 Boolean 과 모호)
        return new SuperAdminLoginSettingData(seq, loginType, true, seq, null, null, null);
    }

    @Test
    @DisplayName("전체 적용을 허용하는 테넌트 — 슈퍼관리자 로그인 방식·superAdminEnforced=true")
    void enforcedTenant() {
        TenantContext.set(TENANT);
        given(superAdminLoginSettingFindService.find()).willReturn(enforced(LoginType.LOCAL));
        given(tenantPolicy.allows(TENANT, TenantFeature.LOGIN_SETTING)).willReturn(true);

        var response = adminLoginSettingUseCase.get(new LoginSettingRequest(null));

        assertThat(response.superAdminEnforced()).isTrue();
        assertThat(response.loginType()).isEqualTo(LoginType.LOCAL);
    }

    @Test
    @DisplayName("SYSTEM_MANAGED(전체 적용 무시) — 슈퍼관리자가 OIDC 전체 적용 중이어도 테넌트 설정·superAdminEnforced=false")
    void systemManagedIgnoresEnforce() {
        TenantContext.set(TENANT);
        given(superAdminLoginSettingFindService.find()).willReturn(enforced(LoginType.OIDC));
        given(tenantPolicy.allows(TENANT, TenantFeature.LOGIN_SETTING)).willReturn(false);
        given(tenantFindService.findByTenantSeq(TENANT))
                .willReturn(TenantData.builder()
                        .tenantSeq(TENANT)
                        .loginType(LoginType.LOCAL)
                        .build());

        var response = adminLoginSettingUseCase.get(new LoginSettingRequest(null));

        assertThat(response.superAdminEnforced()).isFalse();
        assertThat(response.loginType()).isEqualTo(LoginType.LOCAL);
        assertThat(response.configs()).isEmpty();
        assertThat(response.redirectUri()).as("LOCAL 은 IdP 에 등록할 주소가 없다").isNull();
    }

    @Test
    @DisplayName("OIDC 테넌트 — 관리자 화면에 보여 줄 redirectUri = 테넌트 백엔드 주소 + OIDC 콜백 경로")
    void oidcTenantReturnsCallbackUrl() {
        TenantContext.set(TENANT);
        given(tenantFindService.findByTenantSeq(TENANT))
                .willReturn(TenantData.builder()
                        .tenantSeq(TENANT)
                        .loginType(LoginType.OIDC)
                        .build());
        given(clientDomainService.getDomainBackEnd(TENANT)).willReturn("https://acme.example.com");

        var response = adminLoginSettingUseCase.get(new LoginSettingRequest(null));

        assertThat(response.loginType()).isEqualTo(LoginType.OIDC);
        assertThat(response.redirectUri())
                .isEqualTo("https://acme.example.com"
                        + com.stowbase.identity.sso.constants.SsoConstants.Oidc.OIDC_CALLBACK_PATH)
                .endsWith("/api/v1/auth/sso/callback/oidc");
    }
}
