package com.stowbase.identity.adapter.in.web.auth.sso.response;

public record SsoCallbackResponse(String token, String redirectUrl) {}
