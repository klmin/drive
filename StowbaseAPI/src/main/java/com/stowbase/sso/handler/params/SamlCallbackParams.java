package com.stowbase.sso.handler.params;

public record SamlCallbackParams(
        String samlResponse,
        String relayState
)
        implements SsoCallbackParams
{}
