package com.stowbase.identity.application.admin.user.pendingdelete;

import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;

import com.stowbase.audit.enums.EventName;
import com.stowbase.common.AuditMockTest;
import com.stowbase.identity.application.admin.user.pendingdelete.converter.AdminPendingDeleteUserCommandConverter;
import com.stowbase.identity.application.admin.user.pendingdelete.converter.AdminPendingDeleteUserInfoConverter;
import com.stowbase.identity.security.tenant.TenantValidator;
import com.stowbase.identity.user.admin.service.AdminUserFindService;
import com.stowbase.identity.user.admin.service.AdminUserService;
import com.stowbase.identity.user.audit.UserAuditLookupService;
import com.stowbase.identity.user.audit.UserAuditService;
import com.stowbase.identity.user.cleanup.service.UserPermanentDeletionService;
import com.stowbase.identity.user.data.UserDetailData;
import com.stowbase.identity.user.enums.RoleType;
import com.stowbase.identity.user.role.service.UserRoleFindService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;

/**
 * AdminPendingDeleteUserUseCase가 <b>UserAuditService를 어떤 인자로 호출하는지</b>를 검증한다.
 * 기록 내용은 {@code DefaultUserAuditServiceTest}에서 검증한다.
 */
@DisplayName("AdminPendingDeleteUserUseCase 감사 로그 기록 흐름 테스트")
class AdminPendingDeleteUserUseCaseAuditTest extends AuditMockTest {

    @Mock
    private AdminPendingDeleteUserCommandConverter adminPendingDeleteUserCommandConverter;

    @Mock
    private AdminPendingDeleteUserInfoConverter adminPendingDeleteUserInfoConverter;

    @Mock
    private AdminUserFindService adminUserFindService;

    @Mock
    private AdminUserService adminUserService;

    @Mock
    private UserPermanentDeletionService userPermanentDeletionService;

    @Mock
    private TenantValidator tenantValidator;

    @Mock
    private UserAuditLookupService userAuditLookupService;

    @Mock
    private UserAuditService userAuditService;

    @Mock
    private UserRoleFindService userRoleFindService;

    @InjectMocks
    private AdminPendingDeleteUserUseCase adminPendingDeleteUserUseCase;

    // EventName: USER_RESTORE, ADMIN_RESTORE
    @Test
    @DisplayName("restore - rt에 따라 USER_RESTORE/ADMIN_RESTORE로 record(user)를 호출한다")
    void restore_recordsRestoreByRole() {
        var user = userMock(20, RoleType.USER);
        given(userAuditLookupService.findUser(anyInt())).willReturn(user);
        adminPendingDeleteUserUseCase.restore(20);
        verify(userAuditService).record(EventName.USER_RESTORE, user);

        var admin = userMock(21, RoleType.ADMIN);
        given(userAuditLookupService.findUser(anyInt())).willReturn(admin);
        adminPendingDeleteUserUseCase.restore(21);
        verify(userAuditService).record(EventName.ADMIN_RESTORE, admin);
    }

    private UserDetailData userMock(int seq, RoleType role) {
        UserDetailData u = Mockito.mock(UserDetailData.class);
        given(u.getUserSeq()).willReturn(seq);
        given(u.getUserId()).willReturn("user" + seq + "@example.com");
        given(u.getUserName()).willReturn("사용자" + seq);
        // ADMIN_/USER_ 분기 = 대상의 ADMIN 역할 보유(tb_user_role)
        Mockito.lenient().when(userRoleFindService.holds(seq, RoleType.ADMIN)).thenReturn(role == RoleType.ADMIN);
        return u;
    }
}
