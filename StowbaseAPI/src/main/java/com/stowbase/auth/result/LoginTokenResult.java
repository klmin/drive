package com.stowbase.auth.result;

public record LoginTokenResult
(
    String accessToken,
    String refreshToken
)
{
}
