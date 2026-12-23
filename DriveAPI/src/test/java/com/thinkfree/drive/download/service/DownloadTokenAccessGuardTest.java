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
import com.thinkfree.drive.apikey.data.ApiKeyRef;
import com.thinkfree.drive.apikey.service.ApiKeyFindService;
import com.thinkfree.drive.global.exception.ApiRuntimeException;
import com.thinkfree.drive.global.exception.GlobalErrorCode;
import com.thinkfree.drive.global.security.TenantContext;
import com.thinkfree.drive.permission.enums.PermissionErrorCode;
import com.thinkfree.drive.permission.enums.SharePermissionType;
import com.thinkfree.drive.permission.service.AnonymousTenantGuard;
import com.thinkfree.drive.permission.service.ResourcePermissionService;
import com.thinkfree.drive.permission.support.RequestActor;
import com.thinkfree.drive.user.data.UserDetailData;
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
    private static final ApiKeyRef KEY = new ApiKeyRef(5, "hash");

    private final UserFindService userFindService = mock(UserFindService.class);
    private final ResourcePermissionService permissionService = mock(ResourcePermissionService.class);
    private final IpAccessControlService ipAccessControlService = mock(IpAccessControlService.class);
    private final ApiKeyFindService apiKeyFindService = mock(ApiKeyFindService.class);
    private final DownloadTokenAccessGuard guard = new DownloadTokenAccessGuard(
            userFindService,
            permissionService,
            ipAccessControlService,
            apiKeyFindService,
            new AnonymousTenantGuard(userFindService));

    @BeforeEach
    void setTenant() {
        TenantContext.set(TENANT);
        ownerTenant(TENANT);
    }

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    @Test
    @DisplayName("다운로드 권한을 휴지통까지 포함해 확인한다(링크 발급과 같은 기준)")
    void checksDownloadPermission() {
        requester(UserStatus.ACTIVE, RoleType.USER);

        guard.check(FILE, OWNER, REQUESTER, null, IP);

        verify(permissionService)
                .checkPermission(SharePermissionType.DOWNLOAD, FILE, OWNER, RequestActor.user(REQUESTER), null);
    }

    @Test
    @DisplayName("공유 링크의 익명 사용자는 익명으로 확인한다(전체 공개가 풀리면 거절)")
    void anonymousRequester() {
        requester(UserStatus.ACTIVE, RoleType.ANONYMOUS);

        guard.check(FILE, OWNER, REQUESTER, null, IP);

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

        assertThatThrownBy(() -> guard.check(FILE, OWNER, REQUESTER, null, IP)).isInstanceOf(ApiRuntimeException.class);
    }

    @Test
    @DisplayName("비활성 계정은 자기 파일이라도 거절")
    void inactiveRequester() {
        requester(UserStatus.INACTIVE, RoleType.USER);

        assertThatThrownBy(() -> guard.check(FILE, null, REQUESTER, null, IP))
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

        assertThatThrownBy(() -> guard.check(FILE, OWNER, REQUESTER, null, IP))
                .isInstanceOfSatisfying(
                        ApiRuntimeException.class,
                        e -> assertThat(e.getCode()).isEqualTo(GlobalErrorCode.INVALID_USER));
        verifyNoInteractions(permissionService);
    }

    @Test
    @DisplayName("익명 링크는 파일 주인의 테넌트 주소가 아니면 거절(다른 테넌트의 IP 정책으로 검사받지 못하게)")
    void anonymousOnOtherTenantAddress() {
        requester(UserStatus.ACTIVE, RoleType.ANONYMOUS);
        ownerTenant(TENANT + 1);

        assertThatThrownBy(() -> guard.check(FILE, OWNER, REQUESTER, null, IP))
                .isInstanceOfSatisfying(
                        ApiRuntimeException.class,
                        e -> assertThat(e.getCode()).isEqualTo(GlobalErrorCode.INVALID_USER));
        verifyNoInteractions(ipAccessControlService, permissionService);
    }

    @Test
    @DisplayName("익명 링크의 항목 주인 중 하나라도 다른 테넌트면 거절")
    void anonymousWithOwnersOfMixedTenants() {
        requester(UserStatus.ACTIVE, RoleType.ANONYMOUS);
        var owners = List.of(owner(TENANT), owner(TENANT + 1));
        given(userFindService.findDetailsByUserSeqs(List.of(OWNER, OWNER + 1))).willReturn(owners);

        assertThatThrownBy(() -> guard.checkRequester(List.of(OWNER, OWNER + 1), REQUESTER, null, IP))
                .isInstanceOfSatisfying(
                        ApiRuntimeException.class,
                        e -> assertThat(e.getCode()).isEqualTo(GlobalErrorCode.INVALID_USER));
    }

    @Test
    @DisplayName("USER 역할이 회수된 계정은 활성이어도 거절")
    void revokedUserRole() {
        requester(UserStatus.ACTIVE, RoleType.ADMIN);

        assertThatThrownBy(() -> guard.check(FILE, OWNER, REQUESTER, null, IP))
                .isInstanceOfSatisfying(
                        ApiRuntimeException.class,
                        e -> assertThat(e.getCode()).isEqualTo(PermissionErrorCode.ACCESS_DENIED));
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

        assertThatThrownBy(() -> guard.check(FILE, OWNER, REQUESTER, null, IP))
                .isInstanceOfSatisfying(
                        ApiRuntimeException.class, e -> assertThat(e.getCode()).isEqualTo(AccessErrorCode.BLOCKED_IP));
        verifyNoInteractions(permissionService);
    }

    @Test
    @DisplayName("API Key 가 발급한 링크는 IP 제한은 검사하지 않고 권한은 확인한다")
    void apiKeyLink() {
        requester(UserStatus.ACTIVE, RoleType.USER);
        given(apiKeyFindService.isUsable(KEY)).willReturn(true);

        guard.check(FILE, OWNER, REQUESTER, KEY, IP);

        verifyNoInteractions(ipAccessControlService);
        verify(permissionService)
                .checkPermission(SharePermissionType.DOWNLOAD, FILE, OWNER, RequestActor.user(REQUESTER), null);
    }

    @Test
    @DisplayName("발급한 API Key 를 더 쓸 수 없으면 거절")
    void unusableApiKey() {
        requester(UserStatus.ACTIVE, RoleType.USER);
        given(apiKeyFindService.isUsable(KEY)).willReturn(false);

        assertThatThrownBy(() -> guard.check(FILE, OWNER, REQUESTER, KEY, IP))
                .isInstanceOfSatisfying(
                        ApiRuntimeException.class,
                        e -> assertThat(e.getCode()).isEqualTo(PermissionErrorCode.ACCESS_DENIED));
        verifyNoInteractions(permissionService);
    }

    private void ownerTenant(int tenantSeq) {
        var owners = List.of(owner(tenantSeq));
        given(userFindService.findDetailsByUserSeqs(List.of(OWNER))).willReturn(owners);
    }

    private static UserDetailData owner(int tenantSeq) {
        UserDetailData owner = mock(UserDetailData.class);
        given(owner.getTenantSeq()).willReturn(tenantSeq);
        return owner;
    }

    private void requester(UserStatus status, RoleType role) {
        UserDetailWithRolesData user = mock(UserDetailWithRolesData.class);
        given(user.getStatus()).willReturn(status);
        given(user.getTenantSeq()).willReturn(role == RoleType.ANONYMOUS ? null : TENANT);
        given(user.getRoles()).willReturn(List.of(role));
        given(userFindService.findDetailWithRoles(REQUESTER)).willReturn(user);
    }
}
