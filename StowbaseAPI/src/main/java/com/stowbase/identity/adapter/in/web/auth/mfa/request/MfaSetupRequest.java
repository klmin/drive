package com.stowbase.identity.adapter.in.web.auth.mfa.request;

import com.stowbase.identity.user.enums.MfaMethod;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record MfaSetupRequest(
        @NotBlank(message = "Setup Token을 입력해주세요.") String t,
        @NotNull(message = "MFA 방식을 입력해주세요.") MfaMethod m) {}
