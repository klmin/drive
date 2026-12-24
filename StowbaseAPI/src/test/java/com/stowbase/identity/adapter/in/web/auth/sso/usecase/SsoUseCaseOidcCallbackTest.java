package com.stowbase.identity.adapter.in.web.auth.sso.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.stowbase.identity.adapter.in.web.auth.sso.request.SsoOidcCallbackRequest;
import com.stowbase.identity.auth.utils.JwtProvider;
import com.stowbase.identity.sso.provider.enums.SsoProviderProtocolType;
import com.stowbase.identity.sso.registry.SsoServiceRegistry;
import com.stowbase.identity.sso.service.SsoService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

/** OIDC 콜백 — 어떤 실패든 오류 토큰을 담아 프론트로 돌려보낸다(콜백 주소에서 JSON 으로 멈추지 않는다) */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("SsoUseCase — OIDC 콜백 실패도 항상 리다이렉트")
class SsoUseCaseOidcCallbackTest {

    private static final String FRONT = "https://stowbase.test/sso/callback";

    @Mock
    private SsoServiceRegistry ssoServiceRegistry;

    @Mock
    private JwtProvider jwtProvider;

    @Mock
    private SsoService ssoService;

    @InjectMocks
    private SsoUseCase useCase;

    @BeforeEach
    void setUp() {
        when(ssoServiceRegistry.get(SsoProviderProtocolType.OIDC)).thenReturn(ssoService);
        when(ssoService.redirectUrl()).thenReturn(FRONT);
        when(jwtProvider.createSsoErrorToken(anyString(), anyInt(), any()))
                .thenAnswer(inv -> "error:" + inv.getArgument(0));
    }

    @Test
    @DisplayName("IdP 가 error 로 돌려보내면(사용자 취소 등) SSO_020 — code 교환을 시도하지 않는다")
    void idpErrorRedirectsWithError() {
        var response = useCase.handleOidcCallback(new SsoOidcCallbackRequest(null, "state", "access_denied"), "secret");

        assertThat(response.token()).isEqualTo("error:SSO_020");
        assertThat(response.redirectUrl()).isEqualTo(FRONT);
        verify(ssoService, never()).handleCallback(any(), any(), any());
    }

    @Test
    @DisplayName("code·state 가 없으면 SSO_003")
    void missingCodeRedirectsWithInvalidState() {
        var response = useCase.handleOidcCallback(new SsoOidcCallbackRequest(null, null, null), null);

        assertThat(response.token()).isEqualTo("error:SSO_003");
        assertThat(response.redirectUrl()).isEqualTo(FRONT);
    }

    @Test
    @DisplayName("예상하지 못한 예외도 SSO_013 으로 리다이렉트")
    void unexpectedExceptionRedirectsWithInternalError() {
        when(ssoService.handleCallback("code", "state", "secret")).thenThrow(new IllegalStateException("boom"));

        var response = useCase.handleOidcCallback(new SsoOidcCallbackRequest("code", "state", null), "secret");

        assertThat(response.token()).isEqualTo("error:SSO_013");
        assertThat(response.redirectUrl()).isEqualTo(FRONT);
    }
}
