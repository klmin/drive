package com.stowbase.identity.adapter.in.web.loginsetting.request;

import com.stowbase.identity.sso.provider.enums.SsoProviderProtocolType;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

public record SamlConfigRequest(
        @Schema(
                title = "Authentication protocol",
                description =
                        "Protocol discriminator for SAML settings. SAML is not supported yet; requests with saml are rejected.",
                type = "string",
                allowableValues = {"saml"})
        @NotNull
        SsoProviderProtocolType type)
        implements SsoProtocolConfigRequest {}
