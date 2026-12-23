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
import com.thinkfree.drive.user.data.UserDetailData;
import com.thinkfree.drive.user.enums.RoleType;
import com.thinkfree.drive.user.enums.UserStatus;
import com.thinkfree.drive.user.service.UserFindService;
import com.thinkfree.drive.util.MapStructUtil;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 다운로드 링크(토큰)를 쓸 때마다 하는 권한 재확인 — 링크를 발급할 때와 같은 기준(다운로드 권한, 휴지통 포함)이다.
 *
 * <p>파일·버전 링크는 이어받기를 위해 몇 시간 살아 있다({@code download.resumable-expire}). 그 사이 공유가 해제되거나
 * 계정·발급한 API Key 가 비활성화되거나 USER 역할이 회수되면 남은 링크로도 받을 수 없어야 한다. 파일 토큰은 폴더 zip 주소에서도 읽히므로 폴더도 확인한다.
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
        int ownerSeq = MapStructUtil.resolveUserSeq(sharedByUserSeq, requestUserSeq);
        var requester = checkRequester(List.of(ownerSeq), requestUserSeq, issuerKey, clientIp);
        resourcePermissionService.checkPermission(
                SharePermissionType.DOWNLOAD, resourceSeq, ownerSeq, requester, DeletePermissionMode.ANY.toBoolean());
    }

    /**
     * 발급한 키와 요청자 계정(활성, USER 또는 익명)이 아직 유효하고, 자기 테넌트 주소·허용된 IP 에서 열었는지 확인한다.
     * 여러 항목 zip 링크(수명 1분)는 이것만 확인하고 공유 권한은 다시 보지 않는다.
     *
     * @param ownerSeqs 받으려는 항목들의 주인
     */
    public RequestActor checkRequester(
            List<Integer> ownerSeqs, int requestUserSeq, ApiKeyRef issuerKey, String clientIp) {
        if (issuerKey != null && !apiKeyFindService.isUsable(issuerKey)) {
            throw ApiRuntimeException.type(PermissionErrorCode.ACCESS_DENIED);
        }
        var requester = userFindService.findDetailWithRoles(requestUserSeq);
        boolean anonymous = requester.getRoles().contains(RoleType.ANONYMOUS);
        if (requester.getStatus() != UserStatus.ACTIVE
                || !(anonymous || requester.getRoles().contains(RoleType.USER))) {
            throw ApiRuntimeException.type(PermissionErrorCode.ACCESS_DENIED);
        }
        // 익명 계정은 테넌트가 없어 파일 주인의 테넌트로 본다 — 아니면 다른 테넌트 주소로 열어 그쪽 IP 정책으로 검사받을 수 있다
        Stream<Integer> tenantSeqs = anonymous
                ? userFindService.findDetailsByUserSeqs(ownerSeqs).stream().map(UserDetailData::getTenantSeq)
                : Stream.of(requester.getTenantSeq());
        if (!tenantSeqs.allMatch(tenantSeq -> Objects.equals(tenantSeq, TenantContext.get()))) {
            throw ApiRuntimeException.type(GlobalErrorCode.INVALID_USER);
        }
        checkIp(issuerKey == null ? clientIp : null);
        return RequestActor.of(requestUserSeq, anonymous);
    }

    /** 요청 주소의 테넌트 정책을 따른다 — IpAccessFilter 와 같다 */
    private void checkIp(String clientIp) {
        Integer tenantSeq = TenantContext.get();
        if (clientIp != null && tenantSeq != null) {
            ipAccessControlService.checkAllowed(new IpAccessCheckCommand(clientIp, RoleType.USER, tenantSeq));
        }
    }
}
