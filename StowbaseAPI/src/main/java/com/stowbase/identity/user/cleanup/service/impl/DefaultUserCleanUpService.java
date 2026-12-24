package com.stowbase.identity.user.cleanup.service.impl;

import com.stowbase.identity.apikey.service.ApiKeyService;
import com.stowbase.identity.auth.token.service.TokenService;
import com.stowbase.identity.oauth2.connection.service.OAuth2ClientConnectionService;
import com.stowbase.identity.sso.identity.service.UserSsoIdentityService;
import com.stowbase.identity.user.cleanup.UserDataCleaner;
import com.stowbase.identity.user.cleanup.service.UserCleanUpService;
import com.stowbase.identity.user.role.service.UserRoleService;
import com.stowbase.identity.user.token.service.PasswordResetTokenService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Slf4j
@RequiredArgsConstructor
@Transactional
public class DefaultUserCleanUpService implements UserCleanUpService {

    private final List<UserDataCleaner> userDataCleaners;
    private final TokenService tokenService;
    private final UserSsoIdentityService userSsoIdentityService;
    private final ApiKeyService apiKeyService;
    private final UserRoleService userRoleService;
    private final PasswordResetTokenService passwordResetTokenService;
    private final OAuth2ClientConnectionService oAuth2ClientConnectionService;

    @Override
    public void deleteUsersCascade(List<Integer> userList) {
        tokenService.deleteByUsers(userList);
        passwordResetTokenService.deleteByUsers(userList);
        // MCP OAuth 연결·SAS 인가·동의 — 인증은 DELETED 상태로 이미 막히지만 행이 남지 않게
        oAuth2ClientConnectionService.deleteByUsers(userList);
        // API Key 행 삭제 — 인증은 사용자 상태(DELETED) 검사로 이미 401이지만 관리자 키 목록에 ACTIVE로 남던 갭(09-09 실측). INACTIVE 전환은 키 메뉴에서 재활성화될
        // 수 있어 행 삭제로 확정
        apiKeyService.deleteByUsers(userList);
        userDataCleaners.forEach(cleaner -> cleaner.deleteByUsers(userList));
        userSsoIdentityService.deleteByUsers(userList);
        // 역할 행 삭제 — tb_user_role 에 FK·CASCADE 가 없다. 삭제 대기는 복원될 수 있어 여기(완전 삭제)에서만 지운다
        userRoleService.deleteByUsers(userList);
    }
}
