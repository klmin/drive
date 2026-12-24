package com.stowbase.identity.adapter.in.web.auth.sso.request;

import com.stowbase.identity.user.entity.User;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import org.hibernate.validator.constraints.CodePointLength;

public record SsoSignupRequest(
        @NotBlank String e,

        @NotBlank
        @CodePointLength(
                min = 1,
                max = User.USER_NAME_MAX_LENGTH,
                message = "{jakarta.validation.constraints.Size.message}")
        @Schema(maxLength = User.USER_NAME_MAX_LENGTH)
        String n,

        @NotBlank String st) {}
