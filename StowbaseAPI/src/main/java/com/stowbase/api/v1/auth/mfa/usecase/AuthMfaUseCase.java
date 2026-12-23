package com.stowbase.api.v1.auth.mfa.usecase;

import com.stowbase.api.v1.auth.mfa.request.MfaConfirmRequest;
import com.stowbase.api.v1.auth.mfa.request.MfaSetupRequest;
import com.stowbase.api.v1.auth.mfa.response.MfaSetupResponse;
import com.stowbase.api.v1.auth.response.LoginResponse;
import com.stowbase.auditlog.aspect.annotation.AuditLog;
import com.stowbase.auth.service.AuthService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class AuthMfaUseCase {

    private final AuthService authService;

    public MfaSetupResponse setup(MfaSetupRequest request) {
        return MfaSetupResponse.from(authService.setupMfaForLogin(request.t(), request.m()));
    }

    @AuditLog
    public LoginResponse confirm(MfaConfirmRequest request) {
        return LoginResponse.from(authService.confirmMfaForLogin(request.t(), request.c(), request.m()));
    }

    @AuditLog
    public LoginResponse verify(String challengeToken, String code) {
        return LoginResponse.from(authService.verifyMfaLogin(challengeToken, code));
    }
}
