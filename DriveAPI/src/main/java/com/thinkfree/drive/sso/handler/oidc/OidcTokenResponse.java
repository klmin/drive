package com.thinkfree.drive.sso.handler.oidc;

import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record OidcTokenResponse(
        String accessToken,
        String tokenType,
        String idToken,
        Long expiresIn,
        String scope
)
{
}
