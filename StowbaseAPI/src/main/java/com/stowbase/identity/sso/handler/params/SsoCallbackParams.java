package com.stowbase.identity.sso.handler.params;

public sealed interface SsoCallbackParams permits OidcCallbackParams, SamlCallbackParams {}
