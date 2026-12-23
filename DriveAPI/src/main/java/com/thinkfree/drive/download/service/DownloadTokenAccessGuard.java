package com.thinkfree.drive.download.service;

import com.thinkfree.drive.access.dto.IpAccessCheckCommand;
import com.thinkfree.drive.access.service.IpAccessControlService;
import com.thinkfree.drive.apikey.data.ApiKeyRef;
import com.thinkfree.drive.apikey.service.ApiKeyFindService;
import com.thinkfree.drive.global.exception.ApiRuntimeException;
import com.thinkfree.drive.global.exception.GlobalErrorCode;
import com.thinkfree.drive.global.security.TenantContext;
import com.thinkfree.drive.permission.aspect.enums.DeletePermissionMode;
import com.thinkfree.drive.permission.enums.PermissionErrorCode;
import com.thinkfree.drive.permission.enums.SharePermissionType;
import com.thinkfree.drive.permission.service.ResourcePermissionService;
import com.thinkfree.drive.permission.support.RequestActor;
import com.thinkfree.drive.user.enums.RoleType;
import com.thinkfree.drive.user.enums.UserStatus;
import com.thinkfree.drive.user.service.UserFindService;
import com.thinkfree.drive.util.MapStructUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 다운로드 링크(토큰)를 쓸 때마다 하는 권한 재확인 — 링크를 발급할 때와 같은 기준(다운로드 권한, 휴지통 포함)이다.
 *
 * <p>파일·버전 링크는 이어받기를 위해 몇 시간 살아 있다({@code download.resumable-expire}). 그 사이 공유가 해제되거나
 * 계정·발급한 API Key 가 비활성화되면 남은 링크로도 받을 수 없어야 한다. 파일 토큰은 폴더 zip 주소에서도 읽히므로 폴더도 확인한다.
 *
 * <p>다운로드 주소는 로그인 없이 열려 {@code TenantBoundaryFilter}·{@code IpAccessFilter} 가 요청자를 모른다 — 두 검사도 여기서 한다.
 */
@Component
@RequiredArgsConstructor
public class DownloadTokenAccessGuard {

    private final UserFindService userFindService;
    private final ResourcePermissionService resourcePermissionService;
    private final IpAccessControlService ipAccessControlService;
    private final ApiKeyFindService apiKeyFindService;

    /**
     * @param issuerKey 링크를 발급한 API Key. 로그인 사용자가 발급했으면 null
     * @param clientIp 링크를 연 IP. API Key 가 발급한 링크는 {@code IpAccessFilter} 처럼 IP 정책을 검사하지 않는다
     */
    public void check(
            Long resourceSeq, Integer sharedByUserSeq, int requestUserSeq, ApiKeyRef issuerKey, String clientIp) {
        if (issuerKey != null && !apiKeyFindService.isUsable(issuerKey)) {
            throw ApiRuntimeException.type(PermissionErrorCode.ACCESS_DENIED);
        }
        var requester = userFindService.findDetailWithRoles(requestUserSeq);
        if (requester.getStatus() != UserStatus.ACTIVE) {
            throw ApiRuntimeException.type(PermissionErrorCode.ACCESS_DENIED);
        }
        checkTenant(requester.getTenantSeq());
        checkIp(issuerKey == null ? clientIp : null);
        resourcePermissionService.checkPermission(
                SharePermissionType.DOWNLOAD,
                resourceSeq,
                MapStructUtil.resolveUserSeq(sharedByUserSeq, requestUserSeq),
                RequestActor.of(requestUserSeq, requester.getRoles().contains(RoleType.ANONYMOUS)),
                DeletePermissionMode.ANY.toBoolean());
    }

    /** 여러 항목 zip 링크 — 링크를 발급받은 사용자의 테넌트 주소로 열었는지만 확인한다 */
    public void checkTenantOf(int requestUserSeq) {
        checkTenant(userFindService.findDetailByUserSeq(requestUserSeq).getTenantSeq());
    }

    /** 테넌트가 없는 요청자(공유 링크의 익명 사용자)는 어느 주소로든 열 수 있다 */
    private static void checkTenant(Integer requesterTenantSeq) {
        if (requesterTenantSeq != null && !requesterTenantSeq.equals(TenantContext.get())) {
            throw ApiRuntimeException.type(GlobalErrorCode.INVALID_USER);
        }
    }

    /** 요청 주소의 테넌트 정책을 따른다 — IpAccessFilter 와 같다 */
    private void checkIp(String clientIp) {
        Integer tenantSeq = TenantContext.get();
        if (clientIp != null && tenantSeq != null) {
            ipAccessControlService.checkAllowed(new IpAccessCheckCommand(clientIp, RoleType.USER, tenantSeq));
        }
    }
}
