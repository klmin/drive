package com.stowbase.identity.auth.service;

import com.stowbase.audit.aspect.annotation.AuditLog;
import com.stowbase.common.valid.StowbaseAssert;
import com.stowbase.identity.auth.audit.LoginAuditService;
import com.stowbase.identity.auth.exception.AuthErrorCode;
import com.stowbase.identity.auth.result.LoginTokenResult;
import com.stowbase.identity.auth.token.refresh.service.impl.DefaultRefreshTokenService;
import com.stowbase.identity.auth.utils.JwtProvider;
import com.stowbase.identity.auth.utils.UuidV7Generator;
import com.stowbase.identity.user.data.UserIdentity;
import com.stowbase.identity.user.enums.RoleType;
import com.stowbase.identity.user.role.service.UserRoleFindService;
import com.stowbase.identity.user.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 로그인 완료 — 토큰 발급·최근 로그인 시각·접속 기록을 한 트랜잭션으로. 비밀번호·MFA·SSO·entry-key 로그인이 모두 거친다.
 * {@link AuditLog} 는 다른 빈에서 부를 때만 동작하므로 {@link AuthService} 안에 두지 않는다.
 */
@Service
@RequiredArgsConstructor
public class LoginTokenIssuer {

    private final JwtProvider jwtProvider;
    private final DefaultRefreshTokenService refreshTokenService;
    private final UserRoleFindService userRoleFindService;
    private final UserService userService;
    private final LoginAuditService loginAuditService;

    /** 로그인 완료 — 계정이 보유하지 않은 역할이면 LOGIN_FAILED */
    @AuditLog
    @Transactional
    public LoginTokenResult issue(UserIdentity user, RoleType loginRole) {
        Integer userSeq = user.getUserSeq();
        StowbaseAssert.throwIfFalse(userRoleFindService.holds(userSeq, loginRole), AuthErrorCode.LOGIN_FAILED);
        LoginTokenResult tokens = issueTokens(userSeq, loginRole);
        userService.recordLogin(userSeq);
        // 아직 인증 정보가 없어 행위자를 직접 넘긴다
        loginAuditService.recordLoginSuccess(user);
        return tokens;
    }

    /** 기록 없이 토큰만(익명 로그인). 두 토큰 모두 role 클레임 = 로그인 역할 — 필터·재발급이 이 역할 보유를 다시 확인한다 */
    @Transactional
    public LoginTokenResult issueTokens(Integer userSeq, RoleType role) {
        String sessionId = UuidV7Generator.generate();
        String accessToken = jwtProvider.createAccessToken(userSeq, sessionId, role);
        String refreshToken = jwtProvider.createRefreshToken(userSeq, sessionId, role);
        refreshTokenService.saveRefreshToken(userSeq, sessionId, refreshToken);
        return new LoginTokenResult(accessToken, refreshToken);
    }
}
