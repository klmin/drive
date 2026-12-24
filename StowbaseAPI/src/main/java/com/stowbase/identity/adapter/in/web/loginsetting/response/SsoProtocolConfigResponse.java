package com.stowbase.identity.adapter.in.web.loginsetting.response;

public sealed interface SsoProtocolConfigResponse permits OidcConfigResponse, JwtConfigResponse {}
