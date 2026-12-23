package com.thinkfree.drive.api.v1.auth.sso.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.thinkfree.drive.api.v1.auth.sso.converter.SsoResponseConverter;
import com.thinkfree.drive.auth.utils.JwtProvider;
import com.thinkfree.drive.global.exception.ApiRuntimeException;
import com.thinkfree.drive.global.security.TenantContext;
import com.thinkfree.drive.sso.exception.SsoErrorCode;
import com.thinkfree.drive.sso.provider.data.SsoProviderData;
import com.thinkfree.drive.sso.provider.data.SsoProviderDetailData;
import com.thinkfree.drive.sso.provider.enums.SsoProviderProtocolType;
import com.thinkfree.drive.sso.provider.exception.SsoProviderErrorCode;
import com.thinkfree.drive.sso.provider.service.SsoProviderFindService;
import com.thinkfree.drive.sso.registry.SsoServiceRegistry;
import com.thinkfree.drive.sso.result.SsoAuthorizationStart;
import com.thinkfree.drive.sso.result.SsoSessionTokenResult;
import com.thinkfree.drive.sso.service.SsoOidcLoginGuard;
import com.thinkfree.drive.sso.service.SsoService;
import com.thinkfree.drive.sso.session.SsoSessionTokenUseGuard;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

/** 로그인 시작 실패도 프론트로 돌려보내고, 세션 토큰은 한 번만 바꿔 준다 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("SsoUseCase — 로그인 시작 실패 리다이렉트, 세션 토큰 재사용 거절")
class SsoUseCaseLoginStartTest {

    private static final int TENANT = 10;
    private static final String FRONT = "https://drive.test/sso/callback";

    @Mock
    SsoServiceRegistry ssoServiceRegistry;

    @Mock
    SsoProviderFindService ssoProviderFindService;

    @Mock
    SsoOidcLoginGuard ssoOidcLoginGuard;

    @Mock
    JwtProvider jwtProvider;

    @Mock
    SsoService ssoService;

    @Mock
    SsoSessionTokenUseGuard ssoSessionTokenUseGuard;

    @Mock
    SsoResponseConverter ssoResponseConverter;

    @InjectMocks
    SsoUseCase useCase;

    private SsoProviderDetailData detail;

    @BeforeEach
    void setUp() {
        TenantContext.set(TENANT);
        when(ssoServiceRegistry.get(SsoProviderProtocolType.OIDC)).thenReturn(ssoService);
        when(ssoService.redirectUrl()).thenReturn(FRONT);
        when(jwtProvider.createSsoErrorToken(anyString(), anyInt(), any()))
                .thenAnswer(inv -> "error:" + inv.getArgument(0));
        SsoProviderData provider = SsoProviderData.builder()
                .ssoProviderSeq(1)
                .tenantSeq(TENANT)
                .protocolType(SsoProviderProtocolType.OIDC)
                .build();
        detail = SsoProviderDetailData.builder().ssoProviderData(provider).build();
        when(ssoProviderFindService.findDetailById(1)).thenReturn(detail);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    @DisplayName("정상이면 IdP 주소와 바인딩 비밀값, 오류 토큰은 없다")
    void startGoesToIdp() {
        when(ssoService.buildAuthorizationUrl(detail))
                .thenReturn(new SsoAuthorizationStart("https://idp/authorize", "secret"));

        var start = useCase.startLogin(1);

        assertThat(start.redirectUrl()).isEqualTo("https://idp/authorize");
        assertThat(start.browserSecret()).isEqualTo("secret");
        assertThat(start.sessionToken()).isNull();
    }

    @Test
    @DisplayName("provider 가 꺼져 있으면 JSON 오류 대신 오류 토큰을 들고 프론트로")
    void disabledProviderRedirectsToFront() {
        doThrow(ApiRuntimeException.type(SsoErrorCode.PROVIDER_DISABLED))
                .when(ssoOidcLoginGuard)
                .verify(eq(TENANT), any());

        var start = useCase.startLogin(1);

        assertThat(start.redirectUrl()).isEqualTo(FRONT);
        assertThat(start.browserSecret()).isNull();
        assertThat(start.sessionToken()).isEqualTo("error:" + SsoErrorCode.PROVIDER_DISABLED.getErrorCode());
        verify(ssoService, never()).buildAuthorizationUrl(any());
    }

    @Test
    @DisplayName("없는 provider 도 프론트로")
    void missingProviderRedirectsToFront() {
        when(ssoProviderFindService.findDetailById(99))
                .thenThrow(ApiRuntimeException.type(SsoProviderErrorCode.SSO_PROVIDER_NOT_FOUND));

        var start = useCase.startLogin(99);

        assertThat(start.redirectUrl()).isEqualTo(FRONT);
        assertThat(start.sessionToken())
                .isEqualTo("error:" + SsoProviderErrorCode.SSO_PROVIDER_NOT_FOUND.getErrorCode());
    }

    @Test
    @DisplayName("디스커버리 실패 같은 예상 밖 예외는 SSO_013 으로 프론트로")
    void unexpectedFailureRedirectsWithInternalError() {
        when(ssoService.buildAuthorizationUrl(detail)).thenThrow(new IllegalStateException("boom"));

        var start = useCase.startLogin(1);

        assertThat(start.redirectUrl()).isEqualTo(FRONT);
        assertThat(start.sessionToken()).isEqualTo("error:" + SsoErrorCode.INTERNAL_ERROR.getErrorCode());
    }

    @Test
    @DisplayName("이미 쓴 세션 토큰은 INVALID_SSO_SESSION_TOKEN — 로그인 토큰을 다시 만들지 않는다")
    void reusedSessionTokenRejected() {
        Claims claims = Jwts.claims()
                .id("jti-1")
                .add(JwtProvider.CLAIMS_PROTOCOL, "oidc")
                .build();
        when(jwtProvider.getClaims("token")).thenReturn(claims);
        when(ssoSessionTokenUseGuard.markUsed(TENANT, "jti-1", JwtProvider.SSO_SESSION_TOKEN_TTL))
                .thenReturn(false);

        assertThatThrownBy(() -> useCase.resolveSession("token", null))
                .isInstanceOfSatisfying(
                        ApiRuntimeException.class,
                        e -> assertThat(e.getCode()).isEqualTo(SsoErrorCode.INVALID_SSO_SESSION_TOKEN));
        verify(ssoService, never()).resolveSessionToken(any(), any());
    }

    @Test
    @DisplayName("jti 가 없는 세션 토큰도 거절")
    void sessionTokenWithoutIdRejected() {
        Claims claims = Jwts.claims().add(JwtProvider.CLAIMS_PROTOCOL, "oidc").build();
        when(jwtProvider.getClaims("token")).thenReturn(claims);

        assertThatThrownBy(() -> useCase.resolveSession("token", null))
                .isInstanceOfSatisfying(
                        ApiRuntimeException.class,
                        e -> assertThat(e.getCode()).isEqualTo(SsoErrorCode.INVALID_SSO_SESSION_TOKEN));
        verify(ssoSessionTokenUseGuard, never()).markUsed(anyInt(), any(), any());
    }

    @Test
    @DisplayName("처음 쓰는 세션 토큰은 그대로 교환")
    void firstUseExchanged() {
        Claims claims = Jwts.claims()
                .id("jti-1")
                .add(JwtProvider.CLAIMS_PROTOCOL, "oidc")
                .build();
        when(jwtProvider.getClaims("token")).thenReturn(claims);
        when(ssoSessionTokenUseGuard.markUsed(TENANT, "jti-1", JwtProvider.SSO_SESSION_TOKEN_TTL))
                .thenReturn(true);
        when(ssoService.resolveSessionToken(claims, null)).thenReturn(new SsoSessionTokenResult.Error("SSO_001", 401));

        useCase.resolveSession("token", null);

        verify(ssoService).resolveSessionToken(claims, null);
    }
}
