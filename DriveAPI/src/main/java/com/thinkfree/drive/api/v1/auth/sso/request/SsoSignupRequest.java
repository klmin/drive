package com.thinkfree.drive.api.v1.auth.sso.request;

import com.thinkfree.drive.constants.DriveConstants;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import org.hibernate.validator.constraints.CodePointLength;

public record SsoSignupRequest(
        @NotBlank String e,

        @NotBlank
        @CodePointLength(max = DriveConstants.USER_NAME_MAX_LENGTH, message = "{drive.validation.maxLength.message}")
        @Schema(maxLength = DriveConstants.USER_NAME_MAX_LENGTH)
        String n,

        @NotBlank String st) {}
