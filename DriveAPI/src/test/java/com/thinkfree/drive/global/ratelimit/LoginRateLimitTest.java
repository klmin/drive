package com.thinkfree.drive.global.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.thinkfree.drive.api.v1.auth.controller.AuthController;
import com.thinkfree.drive.api.v1.auth.usecase.AuthUseCase;
import com.thinkfree.drive.api.v1.share.controller.ShareController;
import com.thinkfree.drive.api.v1.share.converter.ShareRequestConverter;
import com.thinkfree.drive.api.v1.share.converter.ShareResponseConverter;
import com.thinkfree.drive.api.v1.share.request.ShareLinkAccessRequest;
import com.thinkfree.drive.application.share.ShareUseCase;
import com.thinkfree.drive.auth.cookie.AuthCookieManager;
import com.thinkfree.drive.global.enums.AuthSource;
import com.thinkfree.drive.global.exception.ApiGlobalExceptionHandler;
import com.thinkfree.drive.global.security.CustomUserDetails;
import com.thinkfree.drive.global.security.TenantContext;
import com.thinkfree.drive.global.security.UserDetailDto;
import com.thinkfree.drive.user.enums.RoleType;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

@DisplayName("로그인 요청 수 제한 — 메모리 버킷")
class LoginRateLimitTest {

    final SimpleMeterRegistry meters = new SimpleMeterRegistry();

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    private LoginRateLimitGuard guard(long perAccount, long perIp) {
        return new LoginRateLimitGuard(
                new LocalRateLimiter(),
                new RateLimitProperty(true, perAccount, perIp, 3, 2, 2, 3, 600, 2, 60, 10, 3000),
                meters);
    }

    private static MockHttpServletRequest from(String ip) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr(ip);
        return request;
    }

    @Test
    @DisplayName("메모리 버킷 — 용량만큼 통과, 다음은 기다릴 시간(양수), 키·규칙마다 따로")
    void localBucket() {
        LocalRateLimiter limiter = new LocalRateLimiter();
        RateLimitRule rule = new RateLimitRule("t", 3, Duration.ofMinutes(1));
        for (int i = 0; i < 3; i++) {
            assertThat(limiter.tryConsume("a", rule)).isZero();
        }
        Duration wait = limiter.tryConsume("a", rule);
        assertThat(wait).isPositive().isLessThanOrEqualTo(Duration.ofSeconds(20));
        assertThat(limiter.tryConsume("b", rule)).as("다른 키").isZero();
        assertThat(limiter.tryConsume("a", new RateLimitRule("u", 3, Duration.ofMinutes(1))))
                .as("다른 규칙")
                .isZero();
    }

    @Test
    @DisplayName("MFA 코드 확인 — 같은 사용자 분당 N 번, 다른 사용자는 따로")
    void mfaPerUser() {
        LoginRateLimitGuard guard = guard(10, 100); // mfaPerUser = 2

        guard.checkMfa(7);
        guard.checkMfa(7);
        assertThatThrownBy(() -> guard.checkMfa(7)).isInstanceOf(RateLimitExceededException.class);
        assertThatNoException().isThrownBy(() -> guard.checkMfa(8));
        assertThat(meters.counter("drive.rate.limit.rejected", "rule", "mfa-user")
                        .count())
                .isEqualTo(1);
    }

    @Test
    @DisplayName("재설정 링크 요청 — 같은 아이디는 IP 가 달라도 15분에 N 번, 테넌트가 다르면 따로")
    void resetLinkPerAccount() {
        LoginRateLimitGuard guard = guard(10, 100); // passwordResetLinkPerAccount = 2
        TenantContext.set(1);

        guard.checkPasswordResetLink("victim@test.com", from("10.0.0.1"));
        guard.checkPasswordResetLink(" Victim@Test.com ", from("10.0.0.2"));
        assertThatThrownBy(() -> guard.checkPasswordResetLink("victim@test.com", from("10.0.0.3")))
                .isInstanceOf(RateLimitExceededException.class)
                .satisfies(e -> assertThat(((RateLimitExceededException) e).getRetryAfterSeconds())
                        .as("15분에 2개 → 다음 토큰 약 7.5분")
                        .isBetween(420L, 480L));

        TenantContext.set(2);
        assertThatNoException().isThrownBy(() -> guard.checkPasswordResetLink("victim@test.com", from("10.0.0.1")));
    }

    @Test
    @DisplayName("재설정 링크 요청 — 같은 IP 는 아이디를 바꿔도 분당 N 번")
    void resetLinkPerIp() {
        LoginRateLimitGuard guard = guard(10, 100); // passwordResetLinkPerIp = 3
        TenantContext.set(1);

        guard.checkPasswordResetLink("a@test.com", from("10.0.0.9"));
        guard.checkPasswordResetLink("b@test.com", from("10.0.0.9"));
        guard.checkPasswordResetLink("c@test.com", from("10.0.0.9"));
        assertThatThrownBy(() -> guard.checkPasswordResetLink("d@test.com", from("10.0.0.9")))
                .isInstanceOf(RateLimitExceededException.class);
    }

    @Test
    @DisplayName("설정 화면의 본인 재설정 링크 요청 — 사용자 기준, 로그인 전 요청(아이디 키)과는 따로 센다")
    void myResetLinkPerUser() {
        LoginRateLimitGuard guard = guard(10, 100);

        guard.checkMyPasswordResetLink(5);
        guard.checkMyPasswordResetLink(5);
        assertThatThrownBy(() -> guard.checkMyPasswordResetLink(5)).isInstanceOf(RateLimitExceededException.class);
        assertThatNoException().isThrownBy(() -> guard.checkMyPasswordResetLink(6));
    }

    @Test
    @DisplayName("메모리 버킷은 규칙 기간보다 먼저 버리지 않는다 — 버리면 꽉 찬 새 버킷이 생겨 한도가 늘어남")
    void localBucketIdleExpiryCoversRulePeriod() {
        assertThat(LocalRateLimiter.idleExpiry(new RateLimitRule("short", 1, Duration.ofMinutes(1))))
                .isEqualTo(LocalRateLimiter.IDLE_EXPIRY);
        assertThat(LocalRateLimiter.idleExpiry(new RateLimitRule("long", 1, Duration.ofHours(1))))
                .isEqualTo(Duration.ofHours(1));
    }

    @Test
    @DisplayName("같은 아이디는 IP 가 달라도 분당 N 번 — 대소문자·공백은 같은 아이디")
    void perAccountAcrossIps() {
        TenantContext.set(1);
        LoginRateLimitGuard guard = guard(3, 100);
        guard.checkLogin(RoleType.ADMIN, "admin", from("10.0.0.1"));
        guard.checkLogin(RoleType.ADMIN, "Admin ", from("10.0.0.2"));
        guard.checkLogin(RoleType.ADMIN, "ADMIN", from("10.0.0.3"));
        assertThatThrownBy(() -> guard.checkLogin(RoleType.ADMIN, "admin", from("10.0.0.4")))
                .isInstanceOf(RateLimitExceededException.class)
                .satisfies(e -> {
                    RateLimitExceededException ex = (RateLimitExceededException) e;
                    assertThat(ex.getRule()).isEqualTo("login-account");
                    assertThat(ex.getRetryAfterSeconds()).isBetween(1L, 20L);
                });
        assertThat(meters.counter("drive.rate.limit.rejected", "rule", "login-account")
                        .count())
                .isEqualTo(1.0);
    }

    @Test
    @DisplayName("테넌트·화면마다 따로 — 한 테넌트 공격이 다른 테넌트, 사용자 화면 공격이 관리자 화면을 막지 않는다")
    void separatedByTenantAndScreen() {
        LoginRateLimitGuard guard = guard(1, 100);
        TenantContext.set(1);
        guard.checkLogin(RoleType.USER, "kim", from("10.0.0.1"));
        assertThatThrownBy(() -> guard.checkLogin(RoleType.USER, "kim", from("10.0.0.1")))
                .isInstanceOf(RateLimitExceededException.class);
        assertThatNoException().isThrownBy(() -> guard.checkLogin(RoleType.ADMIN, "kim", from("10.0.0.1")));

        TenantContext.set(2);
        assertThatNoException().isThrownBy(() -> guard.checkLogin(RoleType.USER, "kim", from("10.0.0.1")));

        TenantContext.clear();
        assertThatNoException().isThrownBy(() -> guard.checkLogin(RoleType.SUPER_ADMIN, "kim", from("10.0.0.1")));
    }

    @Test
    @DisplayName("같은 IP 는 아이디가 달라도 분당 N 번, 익명 로그인은 IP 만")
    void perIp() {
        TenantContext.set(1);
        LoginRateLimitGuard guard = guard(100, 2);
        guard.checkLogin(RoleType.USER, "a", from("10.0.0.9"));
        guard.checkLogin(RoleType.USER, "b", from("10.0.0.9"));
        assertThatThrownBy(() -> guard.checkLogin(RoleType.USER, "c", from("10.0.0.9")))
                .isInstanceOf(RateLimitExceededException.class)
                .extracting("rule")
                .isEqualTo("login-ip");

        for (int i = 0; i < 3; i++) {
            guard.checkAnonymousLogin(from("10.0.0.7"));
        }
        assertThatThrownBy(() -> guard.checkAnonymousLogin(from("10.0.0.7")))
                .isInstanceOf(RateLimitExceededException.class);
    }

    @Test
    @DisplayName("꺼져 있으면 제한하지 않는다")
    void disabled() {
        TenantContext.set(1);
        LoginRateLimitGuard guard = new LoginRateLimitGuard(
                new LocalRateLimiter(), new RateLimitProperty(false, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1), meters);
        for (int i = 0; i < 5; i++) {
            guard.checkLogin(RoleType.USER, "kim", from("10.0.0.1"));
            guard.checkAnonymousLogin(from("10.0.0.1"));
        }
    }

    @Test
    @DisplayName("아이디는 원문이 아니라 해시로 키에 들어간다")
    void accountKeyIsHashed() {
        assertThat(LoginRateLimitGuard.accountKey(" Admin"))
                .isEqualTo(LoginRateLimitGuard.accountKey("admin"))
                .hasSize(32)
                .doesNotContain("admin");
    }

    @Test
    @DisplayName("초과하면 429 + Retry-After, 로그인 처리(UseCase)는 부르지 않는다")
    void http429WithRetryAfter() throws Exception {
        TenantContext.set(1);
        AuthUseCase useCase = mock(AuthUseCase.class);
        LoginRateLimitGuard guard = guard(1, 100);
        guard.checkLogin(RoleType.ADMIN, "admin", from("127.0.0.1")); // 하나 써 둔다
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new AuthController(useCase, mock(AuthCookieManager.class), guard))
                .setControllerAdvice(new ApiGlobalExceptionHandler())
                .build();

        mvc.perform(post("/api/v1/auth/admin/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.APPLICATION_JSON)
                        .content("{\"userId\":\"admin\",\"encPwd\":\"x\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.errorCode").value("REQUEST_013"));
        verify(useCase, never()).adminLogin(any(), any());
    }

    @Test
    @DisplayName("공유 링크 열기 — 미로그인은 IP(테넌트별), 로그인은 사용자 기준, 익명 로그인과 버킷이 따로")
    void shareLinkAccess() {
        TenantContext.set(1);
        LoginRateLimitGuard guard = guard(100, 100); // 공유 링크 한도 2
        guard.checkShareLinkAccess(null, from("10.0.0.5"));
        guard.checkShareLinkAccess(null, from("10.0.0.5"));
        assertThatThrownBy(() -> guard.checkShareLinkAccess(null, from("10.0.0.5")))
                .isInstanceOf(RateLimitExceededException.class)
                .extracting("rule")
                .isEqualTo("share-link-ip");
        assertThatNoException().isThrownBy(() -> guard.checkAnonymousLogin(from("10.0.0.5"))); // 익명 로그인은 따로
        assertThatNoException().isThrownBy(() -> guard.checkShareLinkAccess(null, from("10.0.0.6")));

        TenantContext.set(2);
        assertThatNoException().isThrownBy(() -> guard.checkShareLinkAccess(null, from("10.0.0.5"))); // 다른 테넌트

        guard.checkShareLinkAccess(77, from("10.0.0.5"));
        guard.checkShareLinkAccess(77, from("10.0.0.5"));
        assertThatThrownBy(() -> guard.checkShareLinkAccess(77, from("10.0.0.9")))
                .isInstanceOf(RateLimitExceededException.class)
                .extracting("rule")
                .isEqualTo("share-link-user");
        assertThatNoException().isThrownBy(() -> guard.checkShareLinkAccess(78, from("10.0.0.5")));
    }

    @Test
    @DisplayName("공유 링크 컨트롤러 — 초과면 토큰 조회(UseCase) 전에 거절, 익명 세션은 사용자가 아니라 IP 로 센다")
    void shareLinkController() {
        TenantContext.set(1);
        ShareUseCase useCase = mock(ShareUseCase.class);
        LoginRateLimitGuard guard = guard(100, 100);
        ShareController controller = new ShareController(
                useCase, mock(ShareRequestConverter.class), mock(ShareResponseConverter.class), guard);
        // 익명 세션 — 모든 방문자가 같은 익명 계정(userSeq 1)
        CustomUserDetails anonymous = new CustomUserDetails(new UserDetailDto(
                1, "anonymous", "anonymous", RoleType.ANONYMOUS.getAuthority(), AuthSource.INTERNAL, 1, null));

        controller.accessLink(new ShareLinkAccessRequest("t"), anonymous, from("10.0.0.1"));
        controller.accessLink(new ShareLinkAccessRequest("t"), null, from("10.0.0.1"));
        assertThatThrownBy(() -> controller.accessLink(new ShareLinkAccessRequest("t"), anonymous, from("10.0.0.1")))
                .isInstanceOf(RateLimitExceededException.class);
        // 다른 IP 의 익명 방문자는 영향 없음(익명 계정 하나로 묶이지 않음)
        assertThatNoException()
                .isThrownBy(() -> controller.accessLink(new ShareLinkAccessRequest("t"), anonymous, from("10.0.0.2")));
        verify(useCase, times(3)).accessShareLinkByToken(any(), any(), any(), any());
    }
}
