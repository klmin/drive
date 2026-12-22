package com.thinkfree.drive.api.v1.auth.sso.request;

import com.thinkfree.drive.constants.DriveConstants;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record SsoSignupRequest(
        @NotBlank String e,

        @NotBlank @Size(max = DriveConstants.USER_NAME_MAX_LENGTH, message = "{drive.validation.maxLength.message}")
        String n,

        @NotBlank String st) {}
