package com.thinkfree.drive.api.v1.auth.sso.request;

import com.thinkfree.drive.user.entity.User;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record SsoSignupRequest(
        @NotBlank String e,

        @NotBlank @Size(min = 1, max = User.USER_NAME_MAX_LENGTH)
        String n,

        @NotBlank String st) {}
