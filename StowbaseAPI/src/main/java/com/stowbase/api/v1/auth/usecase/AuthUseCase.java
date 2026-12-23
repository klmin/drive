package com.stowbase.api.v1.auth.usecase;

import com.stowbase.api.v1.auth.request.LoginRequest;
import com.stowbase.api.v1.auth.response.AnonymousLoginResponse;
import com.stowbase.api.v1.auth.response.AuthLoginResponse;
import com.stowbase.api.v1.auth.response.LoginConfigResponse;
import com.stowbase.api.v1.auth.response.LoginResponse;
import com.stowbase.auditlog.aspect.annotation.AuditLog;
import com.stowbase.auth.dto.LoginDto;
import com.stowbase.auth.service.AuthService;
import com.stowbase.auth.service.LoginConfigService;
import com.stowbase.global.security.TenantContext;
import com.stowbase.tenant.policy.TenantFeature;
import com.stowbase.tenant.policy.TenantPolicy;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class AuthUseCase {

    private final AuthService authService;
    private final LoginConfigService loginConfigService;
    private final TenantPolicy tenantPolicy;

    @AuditLog
    public AuthLoginResponse login(LoginRequest request) {
        return AuthLoginResponse.from(authService.login(toLoginDto(request), TenantContext.getOrThrow()));
    }

    @AuditLog
    public LoginResponse adminLogin(LoginRequest request) {
        return LoginResponse.from(authService.adminLogin(toLoginDto(request), TenantContext.getOrThrow()));
    }

    @AuditLog
    public LoginResponse superAdminLogin(LoginRequest request) {
        return LoginResponse.from(authService.superAdminLogin(toLoginDto(request)));
    }

    public AnonymousLoginResponse anonymousLogin(String linkToken) {
        return AnonymousLoginResponse.from(authService.anonymousLogin(linkToken));
    }

    public LoginResponse loginWithEntryKey(String entryKey) {
        return LoginResponse.from(authService.loginWithEntryKey(entryKey));
    }

    public void logout(String accessToken, HttpServletRequest httpRequest) {
        authService.logout(accessToken, httpRequest);
    }

    public LoginConfigResponse loginConfig() {
        int tenantSeq = TenantContext.getOrThrow();
        var result = loginConfigService.getLoginConfig(tenantSeq);
        return new LoginConfigResponse(
                result.loginType(),
                result.ssoProviderSeq(),
                result.errorRedirectUrl(),
                tenantPolicy.allows(tenantSeq, TenantFeature.MAIL));
    }

    /** 웹 요청 → 로그인 service 입력 */
    private static LoginDto toLoginDto(LoginRequest request) {
        return new LoginDto(request.getUserId(), request.getEncPwd());
    }
}
