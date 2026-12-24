package com.stowbase.identity.adapter.in.web.admin.loginsetting.request;

import com.stowbase.identity.tenant.enums.LoginType;
import io.swagger.v3.oas.annotations.media.Schema;

public record LoginSettingRequest(
        @Schema(
                title = "Sign-in mode",
                description = "Select local account sign-in or the configured external sign-in mode.")
        LoginType loginType) {}
