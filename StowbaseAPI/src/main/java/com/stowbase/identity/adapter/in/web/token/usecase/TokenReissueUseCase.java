package com.stowbase.identity.adapter.in.web.token.usecase;

import com.stowbase.identity.adapter.in.web.token.response.TokenResponse;
import com.stowbase.identity.auth.token.refresh.service.impl.DefaultRefreshTokenService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class TokenReissueUseCase {

    private final DefaultRefreshTokenService refreshTokenService;

    public TokenResponse reissueTokens(Integer userSeq, String refreshToken, HttpServletRequest httpRequest) {
        var refreshTokenReissueResult = refreshTokenService.reissueTokens(userSeq, refreshToken);
        return TokenResponse.of(refreshTokenReissueResult.accessToken(), refreshTokenReissueResult.refreshToken());
    }
}
