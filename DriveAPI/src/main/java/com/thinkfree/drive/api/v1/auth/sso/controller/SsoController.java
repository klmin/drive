package com.thinkfree.drive.api.v1.auth.sso.controller;

import com.thinkfree.drive.api.response.ApiResponse;
import com.thinkfree.drive.api.v1.auth.sso.request.SsoJwtLoginRequest;
import com.thinkfree.drive.api.v1.auth.sso.request.SsoOidcCallbackRequest;
import com.thinkfree.drive.api.v1.auth.sso.request.SsoSignupRequest;
import com.thinkfree.drive.api.v1.auth.sso.response.SsoJwtLoginResponse;
import com.thinkfree.drive.api.v1.auth.sso.response.SsoSessionResponse;
import com.thinkfree.drive.api.v1.auth.sso.response.SsoSignupResponse;
import com.thinkfree.drive.api.v1.auth.sso.usecase.SsoUseCase;
import com.thinkfree.drive.auth.cookie.AuthCookieManager;
import com.thinkfree.drive.auth.cookie.AuthCookieProperty;
import com.thinkfree.drive.auth.utils.JwtProvider;
import com.thinkfree.drive.sso.constants.SsoConstants;
import com.thinkfree.drive.user.enums.RoleType;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.io.IOException;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@Slf4j
@Tag(name = "SSO")
@RestController
@RequestMapping(SsoConstants.SSO_PATH)
@RequiredArgsConstructor
public class SsoController {

    private static final Duration SSO_SESSION_TOKEN_MAX_AGE = Duration.ofMinutes(1);

    private final SsoUseCase ssoUseCase;
    private final AuthCookieManager authCookieManager;
    private final AuthCookieProperty authCookieProperty;

    @Operation(summary = "Start SSO sign-in", description = "Redirects to the identity provider's authorization page.")
    @GetMapping("/{ssoProviderSeq}/login")
    public void ssoLogin(
            @PathVariable Integer ssoProviderSeq, HttpServletRequest httpRequest, HttpServletResponse response)
            throws IOException {
        var start = ssoUseCase.startLogin(ssoProviderSeq);
        if (start.browserSecret() != null) {
            // 콜백에서 "이 브라우저가 시작한 로그인"인지 확인할 비밀값 — state 와 같은 수명.
            // IdP 에서 돌아오는 요청은 다른 사이트에서 시작된 최상위 GET 이라 Lax 면 실린다
            addHttpOnlyCookie(
                    httpRequest, response, SsoConstants.Oidc.BROWSER_BINDING_COOKIE, start.browserSecret(), (int)
                            JwtProvider.SSO_STATE_TTL.toSeconds());
        }
        if (start.sessionToken() != null) {
            // 시작부터 실패 — 콜백과 같이 오류 세션 토큰을 두고 프론트로 보내면 프론트가 /sso/session 으로 오류를 읽는다
            addHttpOnlyCookie(httpRequest, response, SsoConstants.SSO_SESSION_TOKEN, start.sessionToken(), (int)
                    SSO_SESSION_TOKEN_MAX_AGE.toSeconds());
        }
        response.sendRedirect(start.redirectUrl());
    }

    @Operation(
            summary = "Handle the OIDC callback",
            description =
                    "Processes the identity provider's response, stores a short-lived session cookie, and redirects back to Drive.")
    @GetMapping(SsoConstants.Oidc.OIDC_CALLBACK_SUFFIX)
    public void callback(
            @ModelAttribute @Valid SsoOidcCallbackRequest request,
            @CookieValue(value = SsoConstants.Oidc.BROWSER_BINDING_COOKIE, required = false) String browserSecret,
            HttpServletRequest httpRequest,
            HttpServletResponse response)
            throws IOException {
        // 한 번 쓰고 버린다 — 성공·실패와 상관없이
        clearCookie(httpRequest, response, SsoConstants.Oidc.BROWSER_BINDING_COOKIE);
        var callbackResponse = ssoUseCase.handleOidcCallback(request, browserSecret);
        addHttpOnlyCookie(httpRequest, response, SsoConstants.SSO_SESSION_TOKEN, callbackResponse.token(), (int)
                SSO_SESSION_TOKEN_MAX_AGE.toSeconds());
        response.sendRedirect(callbackResponse.redirectUrl());
    }

    @Operation(
            summary = "Complete SSO sign-in",
            description = "Exchanges the SSO session cookie from the callback for a sign-in result.")
    @GetMapping("/session")
    public ResponseEntity<ApiResponse<SsoSessionResponse>> session(
            @CookieValue(value = SsoConstants.SSO_SESSION_TOKEN, required = false) String ssoSessionToken,
            HttpServletResponse httpResponse,
            HttpServletRequest httpRequest) {
        clearCookie(httpRequest, httpResponse, SsoConstants.SSO_SESSION_TOKEN);
        var response = ssoUseCase.resolveSession(ssoSessionToken, httpRequest);
        if (response instanceof SsoSessionResponse.Login login) {
            authCookieManager.issue(
                    httpRequest, httpResponse, RoleType.USER, login.accessToken(), login.refreshToken());
        }
        return ApiResponse.success(response);
    }

    @Deprecated
    @Operation(summary = "Complete SSO sign-up", deprecated = true)
    @PostMapping("/signup")
    @ResponseStatus(HttpStatus.CREATED)
    public ResponseEntity<ApiResponse<SsoSignupResponse>> signupComplete(
            @Valid @RequestBody SsoSignupRequest request, HttpServletRequest httpServletRequest) {
        var result = ssoUseCase.signup(request, httpServletRequest);
        return ApiResponse.created(result);
    }

    @Operation(
            summary = "Sign in with a JWT",
            description = "Signs in using a JWT issued by a trusted external system.")
    @PostMapping("/jwt")
    public ResponseEntity<ApiResponse<SsoJwtLoginResponse>> jwtLogin(
            @Valid @RequestBody SsoJwtLoginRequest request,
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse) {
        // "이미 로그인" 판단용 — SSO 는 사용자 로그인이라 사용자 쿠키만 본다
        String driveAccessToken =
                AuthCookieManager.resolveAccessToken(httpRequest, RoleType.USER).orElse(null);
        SsoJwtLoginResponse response = ssoUseCase.jwtLogin(request.token(), driveAccessToken, httpRequest);
        if (response instanceof SsoJwtLoginResponse.Login login) {
            authCookieManager.issue(
                    httpRequest, httpResponse, RoleType.USER, login.accessToken(), login.refreshToken());
        }
        return ApiResponse.success(response.httpStatus(), response);
    }

    private void clearCookie(HttpServletRequest request, HttpServletResponse response, String name) {
        addHttpOnlyCookie(request, response, name, null, 0);
    }

    private void addHttpOnlyCookie(
            HttpServletRequest request, HttpServletResponse response, String name, String value, int maxAge) {
        Cookie cookie = new Cookie(name, value);
        cookie.setHttpOnly(true);
        // TLS 가 앞단 프록시에서 끝나면 request.isSecure() 는 false 일 수 있어 로그인 토큰 쿠키 설정(auth.cookie.secure)도 본다.
        // 설정 기본값이 false 라 isSecure() 로 Secure 가 붙던 설치는 그대로 붙는다
        cookie.setSecure(authCookieProperty.secure() || request.isSecure());
        // PATH 테넌트 모드에서는 contextPath 가 /acme 로 에뮬레이션됨 — 테넌트 간 쿠키 공유 방지 (SUBDOMAIN 모드는 "/")
        cookie.setPath(request.getContextPath() + "/");
        cookie.setAttribute("SameSite", "Lax");
        cookie.setMaxAge(maxAge);
        response.addCookie(cookie);
    }
}
