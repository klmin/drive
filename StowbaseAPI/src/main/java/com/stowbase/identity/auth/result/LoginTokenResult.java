package com.stowbase.identity.auth.result;

public record LoginTokenResult(String accessToken, String refreshToken) {}
