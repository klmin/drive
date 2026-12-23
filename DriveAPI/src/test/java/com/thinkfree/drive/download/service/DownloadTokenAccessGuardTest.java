package com.thinkfree.drive.download.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.thinkfree.drive.access.dto.IpAccessCheckCommand;
import com.thinkfree.drive.access.exception.AccessErrorCode;
import com.thinkfree.drive.access.service.IpAccessControlService;
import com.thinkfree.drive.global.exception.ApiRuntimeException;
import com.thinkfree.drive.global.exception.GlobalErrorCode;
import com.thinkfree.drive.global.security.TenantContext;
import com.thinkfree.drive.permission.enums.PermissionErrorCode;
import com.thinkfree.drive.permission.enums.SharePermissionType;
import com.thinkfree.drive.permission.service.ResourcePermissionService;
import com.thinkfree.drive.permission.support.RequestActor;
import com.thinkfree.drive.user.data.UserDetailWithRolesData;
import com.thinkfree.drive.user.enums.RoleType;
import com.thinkfree.drive.user.enums.UserStatus;
import com.thinkfree.drive.user.service.UserFindService;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

@DisplayName("DownloadTokenAccessGuard — 다운로드 링크를 쓸 때마다 권한을 다시 확인한다")
class DownloadTokenAccessGuardTest {

    private static final long FILE = 10L;
    private static final int OWNER = 3;
    private static final int REQUESTER = 7;
    private static final int TENANT = 2;
    private static final String IP = "203.0.113.7";

    private final UserFindService userFindService = mock(UserFindService.class);
    private final ResourcePermissionService permissionService = mock(ResourcePermissionService.class);
    private final IpAccessControlService ipAccessControlService = mock(IpAccessControlService.class);
    private final DownloadTokenAccessGuard guard =
            new DownloadTokenAccessGuard(userFindService, permissionService, ipAccessControlService);

    @BeforeEach
    void setTenant() {
        TenantContext.set(TENANT);
    }

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    @Test
    @DisplayName("다운로드 권한을 휴지통까지 포함해 확인한다(링크 발급과 같은 기준)")
    void checksDownloadPermission() {
        requester(UserStatus.ACTIVE, RoleType.USER);

        guard.check(FILE, OWNER, REQUESTER, IP);

        verify(permissionService)
                .checkPermission(SharePermissionType.DOWNLOAD, FILE, OWNER, RequestActor.user(REQUESTER), null);
    }

    @Test
    @DisplayName("공유 링크의 익명 사용자는 익명으로 확인한다(전체 공개가 풀리면 거절)")
    void anonymousRequester() {
        requester(UserStatus.ACTIVE, RoleType.ANONYMOUS);

        guard.check(FILE, OWNER, REQUESTER, IP);

        verify(permissionService)
                .checkPermission(SharePermissionType.DOWNLOAD, FILE, OWNER, RequestActor.of(REQUESTER, true), null);
    }

    @Test
    @DisplayName("공유가 해제됐으면 거절")
    void revokedShare() {
        requester(UserStatus.ACTIVE, RoleType.USER);
        willThrow(ApiRuntimeException.type(PermissionErrorCode.RESOURCE_NOT_SHARED))
                .given(permissionService)
                .checkPermission(SharePermissionType.DOWNLOAD, FILE, OWNER, RequestActor.user(REQUESTER), null);

        assertThatThrownBy(() -> guard.check(FILE, OWNER, REQUESTER, IP)).isInstanceOf(ApiRuntimeException.class);
    }

    @Test
    @DisplayName("비활성 계정은 자기 파일이라도 거절")
    void inactiveRequester() {
        requester(UserStatus.INACTIVE, RoleType.USER);

        assertThatThrownBy(() -> guard.check(FILE, null, REQUESTER, IP))
                .isInstanceOfSatisfying(
                        ApiRuntimeException.class,
                        e -> assertThat(e.getCode()).isEqualTo(PermissionErrorCode.ACCESS_DENIED));
        verifyNoInteractions(permissionService);
    }

    @Test
    @DisplayName("다른 테넌트 주소로 열면 거절")
    void otherTenantAddress() {
        requester(UserStatus.ACTIVE, RoleType.USER);
        TenantContext.set(TENANT + 1);

        assertThatThrownBy(() -> guard.check(FILE, OWNER, REQUESTER, IP))
                .isInstanceOfSatisfying(
                        ApiRuntimeException.class,
                        e -> assertThat(e.getCode()).isEqualTo(GlobalErrorCode.INVALID_USER));
        verifyNoInteractions(permissionService);
    }

    @ParameterizedTest
    @EnumSource(
            value = RoleType.class,
            names = {"USER", "ANONYMOUS"})
    @DisplayName("테넌트의 접속 IP 제한에 걸리면 거절")
    void blockedIp(RoleType role) {
        requester(UserStatus.ACTIVE, role);
        willThrow(ApiRuntimeException.type(AccessErrorCode.BLOCKED_IP))
                .given(ipAccessControlService)
                .checkAllowed(new IpAccessCheckCommand(IP, RoleType.USER, TENANT));

        assertThatThrownBy(() -> guard.check(FILE, OWNER, REQUESTER, IP))
                .isInstanceOfSatisfying(
                        ApiRuntimeException.class, e -> assertThat(e.getCode()).isEqualTo(AccessErrorCode.BLOCKED_IP));
        verifyNoInteractions(permissionService);
    }

    @Test
    @DisplayName("API Key 가 발급한 링크(IP 없음)는 IP 제한을 검사하지 않는다")
    void ipExemptLink() {
        requester(UserStatus.ACTIVE, RoleType.USER);

        guard.check(FILE, OWNER, REQUESTER, null);

        verifyNoInteractions(ipAccessControlService);
    }

    private void requester(UserStatus status, RoleType role) {
        UserDetailWithRolesData user = mock(UserDetailWithRolesData.class);
        given(user.getStatus()).willReturn(status);
        given(user.getTenantSeq()).willReturn(role == RoleType.ANONYMOUS ? null : TENANT);
        given(user.getRoles()).willReturn(List.of(role));
        given(userFindService.findDetailWithRoles(REQUESTER)).willReturn(user);
    }
}
