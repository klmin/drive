package com.stowbase.auth.token.refresh.result;

public record RefreshTokenReissueResult
(
    String accessToken,
    String refreshToken
)
{
}
