package com.stowbase.identity.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;

import com.stowbase.common.exception.ApiRuntimeException;
import com.stowbase.common.security.TenantContext;
import com.stowbase.identity.auth.exception.AuthErrorCode;
import com.stowbase.identity.auth.publiclink.PublicLinkTenantFinder;
import com.stowbase.identity.auth.result.LoginTokenResult;
import com.stowbase.identity.user.data.UserDetailData;
import com.stowbase.identity.user.enums.RoleType;
import com.stowbase.identity.user.service.UserFindService;
import com.stowbase.platform.basedomain.service.BaseDomainFindService;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
@DisplayName("익명 로그인 — 지금 주소의 테넌트가 가진 공개 링크로만 토큰을 준다")
class AuthServiceAnonymousLoginTest {

    private static final String LINK = "link-token";
    private static final int TENANT = 1;
    private static final int OTHER_TENANT = 2;

    @Mock
    private PublicLinkTenantFinder publicLinkTenantFinder;

    @Mock
    private UserFindService userFindService;

    @Mock
    private LoginTokenIssuer loginTokenIssuer;

    @Mock
    private BaseDomainFindService baseDomainFindService;

    @InjectMocks
    private AuthService authService;

    @BeforeEach
    void setUp() {
        TenantContext.set(TENANT);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    @DisplayName("같은 테넌트의 공개 링크면 익명 사용자 토큰을 준다")
    void sameTenant() {
        UserDetailData anonymous = Mockito.mock(UserDetailData.class);
        given(anonymous.getUserSeq()).willReturn(9);
        given(publicLinkTenantFinder.findTenantSeq(LINK)).willReturn(Optional.of(TENANT));
        given(userFindService.findAnonymousUser()).willReturn(anonymous);
        given(loginTokenIssuer.issueTokens(9, RoleType.ANONYMOUS))
                .willReturn(new LoginTokenResult("access", "refresh"));

        assertThat(authService.anonymousLogin(LINK)).isNotNull();
    }

    @Test
    @DisplayName("다른 테넌트의 링크면 INVALID_TOKEN — 토큰을 만들지 않는다")
    void otherTenant() {
        given(publicLinkTenantFinder.findTenantSeq(LINK)).willReturn(Optional.of(OTHER_TENANT));

        assertInvalidToken();
    }

    @Test
    @DisplayName("공개 링크가 아니면 INVALID_TOKEN — 토큰을 만들지 않는다")
    void notPublicLink() {
        given(publicLinkTenantFinder.findTenantSeq(LINK)).willReturn(Optional.empty());

        assertInvalidToken();
    }

    private void assertInvalidToken() {
        assertThatThrownBy(() -> authService.anonymousLogin(LINK))
                .isInstanceOfSatisfying(
                        ApiRuntimeException.class, e -> assertThat(e.getCode()).isEqualTo(AuthErrorCode.INVALID_TOKEN));
        verifyNoInteractions(loginTokenIssuer);
    }
}
