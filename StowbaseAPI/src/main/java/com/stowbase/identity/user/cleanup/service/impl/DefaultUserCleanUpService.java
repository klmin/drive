package com.stowbase.identity.user.cleanup.service.impl;

import com.stowbase.content.docai.assistant.AssistantConversationRepository;
import com.stowbase.drive.pinnedfolder.service.PinnedFolderService;
import com.stowbase.drive.quota.alert.state.service.UserQuotaAlertStateService;
import com.stowbase.drive.recent.service.RecentService;
import com.stowbase.drive.resource.service.ResourceService;
import com.stowbase.drive.share.service.ShareService;
import com.stowbase.drive.starred.service.StarredService;
import com.stowbase.drive.trash.service.TrashService;
import com.stowbase.identity.apikey.service.ApiKeyService;
import com.stowbase.identity.auth.token.service.TokenService;
import com.stowbase.identity.oauth2.connection.service.OAuth2ClientConnectionService;
import com.stowbase.identity.sso.identity.service.UserSsoIdentityService;
import com.stowbase.identity.user.cleanup.service.UserCleanUpService;
import com.stowbase.identity.user.role.service.UserRoleService;
import com.stowbase.identity.user.token.service.PasswordResetTokenService;
import com.stowbase.notification.service.NotificationService;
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

    private final NotificationService notificationService;
    private final PinnedFolderService pinnedFolderService;
    private final ResourceService resourceService;
    private final ShareService shareService;
    private final StarredService starredService;
    private final RecentService recentService;
    private final TrashService trashService;
    private final UserQuotaAlertStateService userQuotaAlertStateService;
    private final TokenService tokenService;
    private final UserSsoIdentityService userSsoIdentityService;
    private final ApiKeyService apiKeyService;
    private final UserRoleService userRoleService;
    private final PasswordResetTokenService passwordResetTokenService;
    private final OAuth2ClientConnectionService oAuth2ClientConnectionService;
    private final AssistantConversationRepository assistantConversationRepository;

    @Override
    public void deleteUsersCascade(List<Integer> userList) {
        notificationService.deleteByUsers(userList);
        tokenService.deleteByUsers(userList);
        passwordResetTokenService.deleteByUsers(userList);
        // MCP OAuth 연결·SAS 인가·동의 — 인증은 DELETED 상태로 이미 막히지만 행이 남지 않게
        oAuth2ClientConnectionService.deleteByUsers(userList);
        // API Key 행 삭제 — 인증은 사용자 상태(DELETED) 검사로 이미 401이지만 관리자 키 목록에 ACTIVE로 남던 갭(09-09 실측). INACTIVE 전환은 키 메뉴에서 재활성화될
        // 수 있어 행 삭제로 확정
        apiKeyService.deleteByUsers(userList);
        // AI 어시스턴트 대화 — 답변에 문서 내용이 담겨 있다(턴은 FK CASCADE)
        assistantConversationRepository.deleteByUsers(userList);
        pinnedFolderService.unpinFoldersByUsers(userList);
        recentService.deleteByUsers(userList);
        starredService.deleteByUsers(userList);
        trashService.deleteByUserSeqList(userList);
        userQuotaAlertStateService.deleteByUserSeqList(userList);
        shareService.deleteByUsers(userList);
        resourceService.deleteByUsers(userList);
        userSsoIdentityService.deleteByUsers(userList);
        // 역할 행 삭제 — tb_user_role 에 FK·CASCADE 가 없다. 삭제 대기는 복원될 수 있어 여기(완전 삭제)에서만 지운다
        userRoleService.deleteByUsers(userList);
    }
}
