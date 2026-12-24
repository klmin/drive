package com.stowbase.identity.user.cleanup.service;

import com.stowbase.audit.enums.EventName;
import com.stowbase.common.exception.ApiRuntimeException;
import com.stowbase.drive.resource.event.ResourceDeletedEvent;
import com.stowbase.drive.resource.service.ResourceFindService;
import com.stowbase.identity.user.admin.exception.exception.AdminUserErrorCode;
import com.stowbase.identity.user.admin.service.AdminUserFindService;
import com.stowbase.identity.user.admin.service.AdminUserService;
import com.stowbase.identity.user.audit.UserAuditService;
import com.stowbase.identity.user.cleanup.converter.UserCleanUpConverter;
import com.stowbase.identity.user.cleanup.service.dto.UserCleanUpDto;
import com.stowbase.identity.user.data.UserDetailData;
import com.stowbase.identity.user.data.UserPendingDeleteData;
import com.stowbase.identity.user.enums.RoleType;
import com.stowbase.identity.user.role.service.UserRoleFindService;
import com.stowbase.identity.user.service.UserFindService;
import com.stowbase.identity.user.service.UserService;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

@Service
@RequiredArgsConstructor
@Transactional
@Slf4j
public class UserPermanentDeletionService {

    private final UserCleanUpConverter userCleanUpConverter;
    private final AdminUserFindService adminUserFindService;
    private final AdminUserService adminUserService;
    private final ResourceFindService resourceFindService;
    private final UserCleanUpService userCleanUpService;
    private final UserFindService userFindService;
    private final UserService userService;
    private final ApplicationEventPublisher publisher;
    private final UserAuditService userAuditService;
    private final UserRoleFindService userRoleFindService;

    public void deletePermanentlyFromPending(UserCleanUpDto dto) {

        var userPendingDeleteTargetQuery = userCleanUpConverter.toUserPendingDeleteTargetQuery(dto);
        var pendingDeleteTargets = adminUserFindService.findPendingDeleteTargets(userPendingDeleteTargetQuery);
        validatePendingDeleteTargetCount(dto.userSeqList(), pendingDeleteTargets);

        if (pendingDeleteTargets.isEmpty()) {
            return;
        }

        List<Integer> pendingDeleteUserSeqList = pendingDeleteTargets.stream()
                .map(UserPendingDeleteData::getUserSeq)
                .toList();
        deleteUsersAndMarkAsDeleted(pendingDeleteUserSeqList, dto.actorUserSeq(), true);

        // 행위자: WEB(관리자 수동)이든 스케줄러(자동삭제)든 dto.actorUserSeq()로 넘어온 값(WEB=관리자, 스케줄러=슈퍼어드민).
        // 스케줄러 경로는 요청/인증 컨텍스트가 없으므로 actor/tenantSeq를 명시로 override해야 한다.
        UserDetailData actor = userFindService.findDetailByUserSeq(dto.actorUserSeq());
        for (UserPendingDeleteData pendingDeleteTarget : pendingDeleteTargets) {
            EventName eventName = RoleType.ADMIN == pendingDeleteTarget.getRoleType()
                    ? EventName.ADMIN_PERMANENT_DELETE
                    : EventName.USER_PERMANENT_DELETE;
            userAuditService.record(eventName, pendingDeleteTarget, actor, pendingDeleteTarget.getTenantSeq());
        }
    }

    public void deleteUserDirectly(int userSeq, int actorUserSeq) {

        var user = userFindService.findDetailByUserSeq(userSeq);
        // 감사 이벤트용 역할은 삭제 전에 — cascade 가 tb_user_role 행을 지운다
        EventName eventName = userRoleFindService.holds(user.getUserSeq(), RoleType.ADMIN)
                ? EventName.ADMIN_PERMANENT_DELETE
                : EventName.USER_PERMANENT_DELETE;

        deleteUsersAndMarkAsDeleted(List.of(userSeq), actorUserSeq, false);

        userAuditService.record(eventName, user);
    }

    /**
     * 테넌트 삭제용 — 테넌트의 DELETED 가 아닌 계정 전부를 영구 삭제(파일·프로필 스토리지 키 수집 → 연관 행 삭제 → DELETED 표시 → 커밋 후 스토리지 삭제).
     * 보호 사용자 검사·감사 기록은 하지 않는다(테넌트 삭제는 감사 로그 없음). 삭제한 계정 수.
     */
    public int deleteAllInTenant(int tenantSeq, int actorUserSeq) {

        var users = userFindService.findUndeletedDetailsByTenantSeq(tenantSeq);
        if (users.isEmpty()) {
            return 0;
        }

        List<Integer> userSeqList =
                users.stream().map(UserDetailData::getUserSeq).toList();
        deleteUsersAndMarkAsDeleted(userSeqList, actorUserSeq, false);
        return userSeqList.size();
    }

    private void deleteUsersAndMarkAsDeleted(
            List<Integer> userSeqList, int actorUserSeq, boolean requirePendingDelete) {

        // 사용자 행 먼저(모든 쓰기 공통 순서) — 파일 행부터 지우면 업로드 커밋과 교착이 된다.
        // 스토리지 키는 잠근 뒤에 모은다 — 먼저 모으면 그 사이 커밋된 파일·프로필 이미지가 정리에서 빠진다
        var lockedUsers = userService.lockUsersBySeqList(userSeqList);

        List<String> storageKeys = new ArrayList<>();
        for (var user : lockedUsers) {
            if (StringUtils.hasText(user.getProfileImageKey())) {
                storageKeys.add(user.getProfileImageKey());
            }
        }

        var resourceStorageKeys = resourceFindService.findStorageKeysByUserSeqList(userSeqList);
        for (var resourceStorageKey : resourceStorageKeys) {
            storageKeys.add(resourceStorageKey.getResourceSaveName());
        }

        userCleanUpService.deleteUsersCascade(userSeqList);

        var userDeleteMarkQuery =
                userCleanUpConverter.toUserDeleteMarkQuery(userSeqList, actorUserSeq, requirePendingDelete);
        adminUserService.markUsersAsDeleted(userDeleteMarkQuery);

        publisher.publishEvent(new ResourceDeletedEvent(storageKeys));
    }

    private void validatePendingDeleteTargetCount(
            List<Integer> requestedUserSeqList, List<UserPendingDeleteData> pendingDeleteTargets) {
        if (requestedUserSeqList == null) {
            return;
        }
        if (requestedUserSeqList.size() != pendingDeleteTargets.size()) {
            throw ApiRuntimeException.type(AdminUserErrorCode.PERMANENT_DELETE_TARGET_MISMATCH);
        }
    }
}
