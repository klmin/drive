package com.stowbase.identity.adapter.in.web.auth.sso.request;

import jakarta.validation.constraints.NotBlank;

public record SsoJwtLoginRequest(@NotBlank String token) {}
