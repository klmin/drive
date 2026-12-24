package com.stowbase.identity.application.admin.user;

import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;

import com.stowbase.audit.enums.EventName;
import com.stowbase.audit.userlog.service.UserLogFindService;
import com.stowbase.common.AuditMockTest;
import com.stowbase.common.security.TenantContext;
import com.stowbase.identity.application.admin.user.converter.AdminUserCommandConverter;
import com.stowbase.identity.application.admin.user.converter.AdminUserInfoConverter;
import com.stowbase.identity.mfa.service.MfaService;
import com.stowbase.identity.quota.TenantUserQuotaGuard;
import com.stowbase.identity.quota.capacity.StorageCapacityGuard;
import com.stowbase.identity.quota.usage.UserStorageUsageFinder;
import com.stowbase.identity.security.tenant.TenantValidator;
import com.stowbase.identity.tenant.policy.TenantPolicy;
import com.stowbase.identity.user.admin.service.AdminUserService;
import com.stowbase.identity.user.audit.UserAuditLookupService;
import com.stowbase.identity.user.audit.UserAuditService;
import com.stowbase.identity.user.data.UserDetailData;
import com.stowbase.identity.user.service.UserFindService;
import com.stowbase.identity.user.service.UserService;
import com.stowbase.platform.license.service.LicenseService;
import com.stowbase.platform.license.service.SeatLicenseService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;

/**
 * AdminUserUseCase가 <b>UserAuditService를 어떤 인자로 호출하는지</b>를 검증한다.
 * 기록 내용은 {@code DefaultUserAuditServiceTest}에서 검증한다.
 */
@DisplayName("AdminUserUseCase 감사 로그 기록 흐름 테스트")
class AdminUserUseCaseAuditTest extends AuditMockTest {

    private static final int TENANT = 1;

    @Mock
    private AdminUserCommandConverter adminUserCommandConverter;

    @Mock
    private AdminUserInfoConverter adminUserInfoConverter;

    @Mock
    private UserService userService;

    @Mock
    private TenantPolicy tenantPolicy;

    @Mock
    private UserFindService userFindService;

    @Mock
    private UserStorageUsageFinder userStorageUsageFinder;

    @Mock
    private MfaService mfaService;

    @Mock
    private com.stowbase.identity.user.cleanup.service.UserPermanentDeletionService userPermanentDeletionService;

    @Mock
    private LicenseService licenseService;

    @Mock
    private SeatLicenseService seatLicenseService;

    @Mock
    private StorageCapacityGuard storageCapacityGuard;

    @Mock
    private TenantUserQuotaGuard tenantUserQuotaGuard;

    @Mock
    private AdminUserService adminUserService;

    @Mock
    private UserLogFindService userLogFindService;

    @Mock
    private TenantValidator tenantValidator;

    @Mock
    private UserAuditLookupService userAuditLookupService;

    @Mock
    private UserAuditService userAuditService;

    @InjectMocks
    private AdminUserUseCase adminUserUseCase;

    // EventName: USER_TWOFACTOR_RESET
    @Test
    @DisplayName("resetMfa - lookup으로 조회한 유저로 record(USER_TWOFACTOR_RESET)를 호출한다")
    void resetMfa_recordsTwoFactorReset() {
        TenantContext.set(TENANT);
        UserDetailData user = Mockito.mock(UserDetailData.class);
        given(user.getUserSeq()).willReturn(20);
        given(user.getUserId()).willReturn("user20@example.com");
        given(user.getUserName()).willReturn("사용자20");
        given(userAuditLookupService.findUser(anyInt())).willReturn(user);

        adminUserUseCase.resetMfa(20);

        verify(userAuditService).record(EventName.USER_TWOFACTOR_RESET, user);
    }
}
