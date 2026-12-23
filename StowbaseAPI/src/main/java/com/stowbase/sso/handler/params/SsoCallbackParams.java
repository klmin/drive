package com.stowbase.sso.handler.params;

public sealed interface SsoCallbackParams permits OidcCallbackParams, SamlCallbackParams {}
